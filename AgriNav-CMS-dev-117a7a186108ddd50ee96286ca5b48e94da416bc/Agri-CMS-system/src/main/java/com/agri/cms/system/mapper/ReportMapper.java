package com.agri.cms.system.mapper;

import com.baomidou.dynamic.datasource.annotation.DS;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** B-13 只读统计。所有来源先限定日期和登录账号的数据范围。 */
@Mapper
public interface ReportMapper {
    record Scope(boolean admin, String userId, String phone,
                 boolean deptScoped, List<String> deptPhones, List<String> deptUserIds) { }
    record Filter(String district, String workType, boolean operatorSelected, String assigneeId, String operatorPhone) {
        public static final Filter ALL = new Filter(null, null, false, null, null);
    }
    record Window(LocalDateTime from, LocalDateTime until, Scope scope, Filter filter, boolean plotGroups) { }

    String OPEN = "<script>";
    String CLOSE = "</script>";

    String ADDRESS_DISTRICT = """
            COALESCE(NULLIF(BTRIM(CASE WHEN lp.address LIKE '%/%' THEN split_part(lp.address, '/', 1)
                ELSE substring(lp.address from '([^省市]+[区县])') END), ''), '未划分片区')
            """;

    String PLOT_GROUPS = """
            <choose>
              <when test="window.plotGroups">
                LEFT JOIN public.land_plot_group_assignment ga ON ga.land_plot_id = lp.id AND ga.group_type = 'REGION'
                LEFT JOIN public.land_plot_group rg ON rg.group_type = ga.group_type AND rg.group_code = ga.group_code
              </when>
              <otherwise>
                LEFT JOIN LATERAL (SELECT NULL::text AS group_code, NULL::text AS group_name) rg ON true
              </otherwise>
            </choose>
            """;
    String DISTRICT_COLUMNS = """
            COALESCE(NULLIF(BTRIM(dept.dept_name), ''), rg.group_name, """ + ADDRESS_DISTRICT + """
            ) AS district,
            CASE WHEN NULLIF(BTRIM(dept.dept_name), '') IS NOT NULL THEN 'dept:' || dept.dept_id::text
                 WHEN rg.group_code IS NOT NULL THEN 'region:' || rg.group_code
                 ELSE 'address:' || """ + ADDRESS_DISTRICT + """
            END AS district_key
            """;

    // A date-cohort source uses the same district and work-type keys regardless of the metric.
    String TYPE_COLUMNS = """
            COALESCE(ty.id::text, NULLIF(BTRIM(src.raw_work_type), ''), '__unknown') AS work_key,
            COALESCE(NULLIF(ty.work_name, ''), NULLIF(BTRIM(src.raw_work_type), ''), '未登记类型') AS work_name
            """;
    String DIMENSION_JOINS = """
            LEFT JOIN public.land_plot lp ON lp.id = src.plot_id AND lp.is_deleted = 0
            LEFT JOIN public.sys_dept dept ON dept.dept_id = lp.dept_id
            """ + PLOT_GROUPS + """
            LEFT JOIN LATERAL (
                SELECT w.id, w.work_name
                FROM public.work w
                WHERE w.is_deleted IS NOT TRUE
                    AND (w.id::text = BTRIM(src.raw_work_type) OR w.work_name = BTRIM(src.raw_work_type))
                ORDER BY (w.id::text = BTRIM(src.raw_work_type)) DESC, w.id
                LIMIT 1
            ) ty ON true
            """;
    String DIMENSION_FILTER = """
            (#{window.filter.district,jdbcType=VARCHAR} IS NULL OR district_key = #{window.filter.district,jdbcType=VARCHAR})
            AND (#{window.filter.workType,jdbcType=VARCHAR} IS NULL OR work_key = #{window.filter.workType,jdbcType=VARCHAR})
            """;
    String PHONE_FILTER = """
            (NOT #{window.filter.operatorSelected} OR BTRIM(phone_number) = #{window.filter.operatorPhone,jdbcType=VARCHAR})
            """;
    String DISPATCH_OPERATOR_FILTER = """
            (NOT #{window.filter.operatorSelected} OR assignee_id = #{window.filter.assigneeId,jdbcType=VARCHAR})
            """;

    // 队长片区过滤：按机手手机号匹配（轨迹/结算）。子查询内列名唯一，直接用裸列名。
    // 空集合时用 AND false 兜底，避免 IN () 语法错误。
    String PHONE_DEPT_SCOPE = """
            <if test="window.scope.deptScoped">
              <choose>
                <when test="window.scope.deptPhones.size() > 0">
                  AND phone_number IN
                  <foreach collection="window.scope.deptPhones" item="deptPhone" open="(" separator="," close=")">
                    #{deptPhone}
                  </foreach>
                </when>
                <otherwise>AND false</otherwise>
              </choose>
            </if>
            """;

    // 队长片区过滤：按机手 user_id 匹配（派单 assignee_id）。
    String USER_DEPT_SCOPE = """
            <if test="window.scope.deptScoped">
              <choose>
                <when test="window.scope.deptUserIds.size() > 0">
                  AND assignee_id IN
                  <foreach collection="window.scope.deptUserIds" item="deptUserId" open="(" separator="," close=")">
                    #{deptUserId}
                  </foreach>
                </when>
                <otherwise>AND false</otherwise>
              </choose>
            </if>
            """;

    String TRAJECTORY_SOURCE = """
            trajectory_source AS (
                SELECT ti.trajectory_info_id AS id, ti.phone_number, ti.start_time, ti.plot_id,
                       ti.farm_work_id, ti.created_by,
                       ti.work_type AS raw_work_type, ti.start_time::date AS day, COALESCE(ti.area, 0) AS area,
                       CASE WHEN ti.area IS NOT NULL AND ti.area >= 0 AND ti.end_time > ti.start_time
                            THEN EXTRACT(EPOCH FROM (ti.end_time - ti.start_time)) / 3600.0 END AS hours,
                       COALESCE(NULLIF(BTRIM(ti.phone_number), ''), '') AS operator_key
                FROM public.trajectory_info ti
                WHERE ti.status = 1 AND ti.start_time >= #{window.from} AND ti.start_time &lt; #{window.until}
                  AND (#{window.scope.admin} OR #{window.scope.deptScoped}
                       OR ti.created_by = #{window.scope.userId}
                       OR ti.phone_number = #{window.scope.phone,jdbcType=VARCHAR})
            """ + PHONE_DEPT_SCOPE + """
            ), trajectory_dimensions AS (
                SELECT src.*, """ + DISTRICT_COLUMNS + ", " + TYPE_COLUMNS + """
                FROM trajectory_source src
                """ + DIMENSION_JOINS + """
            )
            """;
    String TRAJECTORIES = "WITH " + TRAJECTORY_SOURCE + """
            , work AS (
                SELECT * FROM trajectory_dimensions WHERE """ + DIMENSION_FILTER + " AND " + PHONE_FILTER + """
            )
            """;

    String DISPATCH_SOURCE = """
            dispatch_source AS (
                SELECT wd.id, wd.farm_work_id, wd.status, wd.complete_time, wd.plot_id,
                       wd.work_type AS raw_work_type, wd.assignee_id
                FROM public.work_dispatch wd
                WHERE wd.status IN ('DISPATCHED', 'ACCEPTED', 'COMPLETED', 'TIMEOUT')
                  AND wd.dispatch_time >= #{window.from} AND wd.dispatch_time &lt; #{window.until}
                  AND (#{window.scope.admin} OR #{window.scope.deptScoped}
                       OR wd.assignee_id = #{window.scope.userId}
                       OR wd.dispatch_by = #{window.scope.userId})
            """ + USER_DEPT_SCOPE + """
            ), dispatch_types AS (
                SELECT id, status, complete_time, plot_id, raw_work_type, assignee_id
                FROM dispatch_source d
                WHERE NULLIF(BTRIM(d.raw_work_type), '') IS NOT NULL
                   OR NOT EXISTS (SELECT 1 FROM public.farm_work_type f WHERE f.farm_work_id = d.farm_work_id)
                UNION ALL
                SELECT d.id, d.status, d.complete_time, d.plot_id,
                       COALESCE(NULLIF(BTRIM(ft.work_name), ''), f.work_type_id::text), d.assignee_id
                FROM dispatch_source d JOIN public.farm_work_type f ON f.farm_work_id = d.farm_work_id
                LEFT JOIN public.work_type ft ON ft.id = f.work_type_id
                WHERE NULLIF(BTRIM(d.raw_work_type), '') IS NULL
            ), dispatch_dimensions AS (
                SELECT src.*, """ + DISTRICT_COLUMNS + ", " + TYPE_COLUMNS + """
                FROM dispatch_types src
                """ + DIMENSION_JOINS + """
            )
            """;

    String SETTLEMENT_SOURCE = """
            settlement_source AS (
                SELECT s.id, s.create_time, s.total_amount, s.phone_number
                FROM public.settlement s
                WHERE s.create_time >= #{window.from} AND s.create_time &lt; #{window.until}
                  AND (#{window.scope.admin} OR #{window.scope.deptScoped}
                       OR s.phone_number = #{window.scope.phone,jdbcType=VARCHAR})
            """ + PHONE_DEPT_SCOPE + """
            )
            """;

    String SETTLEMENT_DETAIL_SOURCE = """
            settlement_details AS (
                SELECT s.id, s.create_time, si.amount AS total_amount,
                       COALESCE(ti.plot_id, si.plot_id) AS plot_id,
                       COALESCE(NULLIF(BTRIM(ti.work_type), ''), si.work_type) AS raw_work_type,
                       COALESCE(NULLIF(BTRIM(ti.phone_number), ''), s.phone_number) AS phone_number
                FROM settlement_source s
                JOIN public.settlement_item si ON si.settlement_id = s.id
                LEFT JOIN public.trajectory_info ti ON ti.trajectory_info_id = si.trajectory_info_id
                WHERE (#{window.scope.admin} OR #{window.scope.deptScoped}
                       OR ti.trajectory_info_id IS NULL
                       OR ti.created_by = #{window.scope.userId}
                       OR ti.phone_number = #{window.scope.phone,jdbcType=VARCHAR})
              <if test="window.scope.deptScoped">
                <choose>
                  <when test="window.scope.deptPhones.size() > 0">
                    AND ti.phone_number IN
                    <foreach collection="window.scope.deptPhones" item="deptPhone" open="(" separator="," close=")">
                      #{deptPhone}
                    </foreach>
                  </when>
                  <otherwise>AND false</otherwise>
                </choose>
              </if>
            ), settlement_dimensions AS (
                SELECT src.*, """ + DISTRICT_COLUMNS + ", " + TYPE_COLUMNS + """
                FROM settlement_details src
                """ + DIMENSION_JOINS + """
            )
            """;

    String SETTLEMENTS = "WITH " + SETTLEMENT_SOURCE + """
            <choose>
              <when test="window.filter.district != null or window.filter.workType != null or window.filter.operatorSelected">
                , """ + SETTLEMENT_DETAIL_SOURCE + """
                , scoped_settlement AS (
                    SELECT id, create_time, total_amount FROM settlement_dimensions
                    WHERE """ + DIMENSION_FILTER + " AND " + PHONE_FILTER + """
                )
              </when>
              <otherwise>
                , scoped_settlement AS (SELECT id, create_time, total_amount FROM settlement_source)
              </otherwise>
            </choose>
            """;

    // 与机手管理共用 operator 角色。名册只补齐可见机手，不参与面积、任务或异常统计。
    String ROSTER = """
            roster AS (
                SELECT u.user_id::text AS assignee_id, BTRIM(u.user_name) AS operator_key,
                       COALESCE(d.dept_name, '未划分片区') AS district, 'dept:' || d.dept_id AS district_key
                FROM public.sys_user u LEFT JOIN public.sys_dept d ON d.dept_id = u.dept_id
                WHERE u.del_flag = '0' AND EXISTS (
                    SELECT 1 FROM public.sys_user_role ur JOIN public.sys_role r ON r.role_id = ur.role_id
                    WHERE ur.user_id = u.user_id AND r.role_key = 'operator' AND r.del_flag = '0'
                )
            ), visible_operators AS (
                SELECT * FROM roster WHERE (#{window.scope.admin} OR #{window.scope.deptScoped})
            """ + USER_DEPT_SCOPE + """
            )
            """;

    @Select(OPEN + "WITH " + TRAJECTORY_SOURCE + "," + DISPATCH_SOURCE + "," + SETTLEMENT_SOURCE + ","
            + SETTLEMENT_DETAIL_SOURCE + "," + ROSTER + """
            SELECT district_key, district, work_key, work_name, phone_number, NULL::text AS assignee_id
            FROM trajectory_dimensions
            UNION
            SELECT district_key, district, work_key, work_name, NULL::text, assignee_id FROM dispatch_dimensions
            UNION
            SELECT district_key, district, work_key, work_name, phone_number, NULL::text FROM settlement_dimensions
            UNION
            SELECT district_key, district, NULL::text, NULL::text, operator_key, assignee_id FROM visible_operators
            """ + CLOSE)
    List<Map<String, Object>> selectFilterCatalog(@Param("window") Window window);


    @Select(OPEN + TRAJECTORIES + """
            SELECT COUNT(*) AS tasks, COALESCE(SUM(w.area), 0) AS area, SUM(w.hours) AS hours,
                   SUM(w.area) FILTER (WHERE w.hours IS NOT NULL) AS efficiency_area,
                   COUNT(*) FILTER (WHERE EXISTS (SELECT 1 FROM public.review_request rr
                              WHERE rr.trajectory_info_id = w.id)) AS review
            FROM work w
            """ + CLOSE)
    Map<String, Object> selectKpi(@Param("window") Window window);

    @Select(OPEN + SETTLEMENTS + "SELECT SUM(total_amount) AS amount, COUNT(DISTINCT id) AS entries FROM scoped_settlement" + CLOSE)
    Map<String, Object> selectSettlementKpi(@Param("window") Window window);

    @Select(OPEN + "WITH " + DISPATCH_SOURCE + """
            SELECT district,
                   COUNT(DISTINCT id) FILTER (WHERE status = 'COMPLETED'
                       AND complete_time &lt; #{window.until}) AS done, COUNT(DISTINCT id) AS total
            FROM dispatch_dimensions WHERE """ + DIMENSION_FILTER + " AND " + DISPATCH_OPERATOR_FILTER + """
            GROUP BY district
            """ + CLOSE)
    List<Map<String, Object>> selectDispatchCompletion(@Param("window") Window window);

    @Select(OPEN + TRAJECTORIES + """
            SELECT to_char(day, 'YYYY-MM-DD') AS day, SUM(area) AS area, COUNT(*) AS tasks
            FROM work GROUP BY day
            """ + CLOSE)
    List<Map<String, Object>> selectDaily(@Param("window") Window window);

    @Select(OPEN + TRAJECTORIES + """
            SELECT to_char(start_time, 'YYYY-MM') AS month, SUM(area) AS area
            FROM work GROUP BY month
            """ + CLOSE)
    List<Map<String, Object>> selectMonthlyArea(@Param("window") Window window);

    @Select(OPEN + SETTLEMENTS + """
            SELECT to_char(create_time, 'YYYY-MM') AS month, SUM(total_amount) AS amount
            FROM scoped_settlement GROUP BY month
            """ + CLOSE)
    List<Map<String, Object>> selectMonthlySettlement(@Param("window") Window window);

    @Select(OPEN + TRAJECTORIES + """
            SELECT w.district, SUM(w.area) AS area, SUM(w.hours) AS hours,
                   SUM(w.area) FILTER (WHERE w.hours IS NOT NULL) AS efficiency_area,
                   COUNT(*) FILTER (WHERE EXISTS (SELECT 1 FROM public.review_request rr
                              WHERE rr.trajectory_info_id = w.id)) AS review
            FROM work w GROUP BY w.district ORDER BY area DESC, w.district
            """ + CLOSE)
    List<Map<String, Object>> selectDistricts(@Param("window") Window window);

    /** 同一农活、地块及机手的已完成派单必须能唯一确定农机。重复派单不重复累计轨迹。 */
    @Select(OPEN + TRAJECTORIES + """
            , matched AS (
                SELECT w.id, MIN(wd.machine_id) AS machine_id
                FROM work w JOIN public.work_dispatch wd
                  ON wd.farm_work_id = w.farm_work_id AND wd.plot_id = w.plot_id
                 AND wd.status = 'COMPLETED' AND wd.dispatch_time &lt;= w.start_time
                 AND (wd.assignee_id = NULLIF(w.created_by, '')
                      OR (NULLIF(w.created_by, '') IS NULL AND wd.assignee_name = NULLIF(w.operator_key, '')))
                WHERE NULLIF(BTRIM(wd.machine_id), '') IS NOT NULL
                GROUP BY w.id HAVING COUNT(DISTINCT wd.machine_id) = 1
            )
            SELECT COALESCE(NULLIF(am.name, ''), am.id) AS name, mt.name AS model,
                   COUNT(*) AS tasks, COUNT(w.hours) AS measured,
                   SUM(w.area) FILTER (WHERE w.hours IS NOT NULL) AS area, SUM(w.hours) AS hours
            FROM work w JOIN matched m ON m.id = w.id
            JOIN public.agricultural_machinery am ON am.id = m.machine_id
            LEFT JOIN public.agricultural_machinery_type mt ON mt.id = am.type_id
            GROUP BY am.id, am.name, mt.name ORDER BY area DESC NULLS LAST, am.id
            """ + CLOSE)
    List<Map<String, Object>> selectMachineEfficiency(@Param("window") Window window);

    @Select(OPEN + TRAJECTORIES + "," + ROSTER + """
            , workload AS (
                SELECT operator_key, STRING_AGG(DISTINCT district, '、' ORDER BY district) AS district,
                       SUM(area) AS area, COUNT(*) AS tasks
                FROM work GROUP BY operator_key
            ), ranked AS (
                SELECT * FROM workload
                UNION ALL
                SELECT v.operator_key, v.district, 0, 0 FROM visible_operators v
                WHERE NOT EXISTS (SELECT 1 FROM workload w WHERE w.operator_key = v.operator_key)
                  AND (#{window.filter.district,jdbcType=VARCHAR} IS NULL OR v.district_key = #{window.filter.district,jdbcType=VARCHAR})
                  AND """ + DISPATCH_OPERATOR_FILTER + """
            )
            SELECT ranked.*, ROW_NUMBER() OVER (ORDER BY operator_key) AS operator_number
            FROM ranked ORDER BY area DESC, tasks DESC, operator_key
            """ + CLOSE)
    List<Map<String, Object>> selectOperatorWorkload(@Param("window") Window window);

    @Select(OPEN + TRAJECTORIES + """
            SELECT w.id, w.day::text AS day, w.district, w.operator_key,
                   COALESCE(ST_NPoints(tp.points), 0) AS point_count,
                   (SELECT COUNT(*) FROM public.trajectory_exclude te
                    WHERE te.trajectory_info_id = w.id) AS excluded
            FROM work w LEFT JOIN public.trajectory_points tp ON tp.trajectory_id = w.id
            ORDER BY w.start_time DESC, w.id
            """ + CLOSE)
    List<Map<String, Object>> selectAnomalyOrders(@Param("window") Window window);

    @Select(OPEN + TRAJECTORIES + """
            , correction_states AS (
                SELECT DISTINCT ON (ce.trajectory_id, ce.point_key) ce.trajectory_id, ce.action
                FROM public.trajectory_correction_event ce JOIN work w ON w.id = ce.trajectory_id
                ORDER BY ce.trajectory_id, ce.point_key, ce.id DESC
            )
            SELECT trajectory_id AS id, COUNT(*) FILTER (WHERE action = 'MARK') AS marked,
                   COUNT(*) FILTER (WHERE action = 'EXCLUDE') AS excluded
            FROM correction_states GROUP BY trajectory_id
            """ + CLOSE)
    List<Map<String, Object>> selectCurrentCorrections(@Param("window") Window window);
}

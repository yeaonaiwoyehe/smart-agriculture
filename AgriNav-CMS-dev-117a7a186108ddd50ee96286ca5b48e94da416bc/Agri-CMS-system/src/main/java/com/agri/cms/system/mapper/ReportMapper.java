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
@DS("pg")
public interface ReportMapper {
    record Scope(boolean admin, String userId, String phone) { }
    record Window(LocalDateTime from, LocalDateTime until, Scope scope) { }

    String DISTRICT = """
            COALESCE(NULLIF(BTRIM(CASE WHEN lp.address LIKE '%/%' THEN split_part(lp.address, '/', 1)
                ELSE substring(lp.address from '([^省市]+[区县])') END), ''), '未划分片区')
            """;

    String TRAJECTORIES = """
            WITH work AS (
                SELECT ti.trajectory_info_id AS id, ti.phone_number, ti.start_time,
                       ti.start_time::date AS day, COALESCE(ti.area, 0) AS area,
                       CASE WHEN ti.area IS NOT NULL AND ti.area >= 0 AND ti.end_time > ti.start_time
                            THEN EXTRACT(EPOCH FROM (ti.end_time - ti.start_time)) / 3600.0 END AS hours,
                       """ + DISTRICT + """
                         AS district,
                       COALESCE(NULLIF(BTRIM(ti.phone_number), ''), '') AS operator_key
                FROM public.trajectory_info ti
                LEFT JOIN public.land_plot lp ON lp.id = ti.plot_id AND lp.is_deleted = 0
                WHERE ti.status = 1 AND ti.start_time >= #{window.from} AND ti.start_time < #{window.until}
                  AND (#{window.scope.admin} OR ti.created_by = #{window.scope.userId}
                       OR ti.phone_number = #{window.scope.phone,jdbcType=VARCHAR})
            )
            """;

    String SETTLEMENTS = """
            WITH scoped_settlement AS (
                SELECT s.create_time, s.total_amount
                FROM public.settlement s
                WHERE s.create_time >= #{window.from} AND s.create_time < #{window.until}
                  AND (#{window.scope.admin} OR s.phone_number = #{window.scope.phone,jdbcType=VARCHAR})
            )
            """;

    @Select(TRAJECTORIES + """
            SELECT COUNT(*) AS tasks, COALESCE(SUM(w.area), 0) AS area, SUM(w.hours) AS hours,
                   SUM(w.area) FILTER (WHERE w.hours IS NOT NULL) AS efficiency_area,
                   COUNT(*) FILTER (WHERE EXISTS (SELECT 1 FROM public.review_request rr
                              WHERE rr.trajectory_info_id = w.id)) AS review
            FROM work w
            """)
    Map<String, Object> selectKpi(@Param("window") Window window);

    @Select(SETTLEMENTS + "SELECT SUM(total_amount) AS amount, COUNT(*) AS entries FROM scoped_settlement")
    Map<String, Object> selectSettlementKpi(@Param("window") Window window);

    @Select("""
            SELECT
            """ + DISTRICT + """
                     AS district,
                   COUNT(*) FILTER (WHERE wd.status = 'COMPLETED'
                       AND wd.complete_time < #{window.until}) AS done, COUNT(*) AS total
            FROM public.work_dispatch wd
            LEFT JOIN public.land_plot lp ON lp.id = wd.plot_id AND lp.is_deleted = 0
            WHERE wd.status IN ('DISPATCHED', 'ACCEPTED', 'COMPLETED', 'TIMEOUT')
              AND wd.dispatch_time >= #{window.from} AND wd.dispatch_time < #{window.until}
              AND (#{window.scope.admin} OR wd.assignee_id = #{window.scope.userId}
                   OR wd.dispatch_by = #{window.scope.userId})
            GROUP BY district
            """)
    List<Map<String, Object>> selectDispatchCompletion(@Param("window") Window window);

    @Select(TRAJECTORIES + """
            SELECT to_char(day, 'YYYY-MM-DD') AS day, SUM(area) AS area, COUNT(*) AS tasks
            FROM work GROUP BY day
            """)
    List<Map<String, Object>> selectDaily(@Param("window") Window window);

    @Select(TRAJECTORIES + """
            SELECT to_char(start_time, 'YYYY-MM') AS month, SUM(area) AS area
            FROM work GROUP BY month
            """)
    List<Map<String, Object>> selectMonthlyArea(@Param("window") Window window);

    @Select(SETTLEMENTS + """
            SELECT to_char(create_time, 'YYYY-MM') AS month, SUM(total_amount) AS amount
            FROM scoped_settlement GROUP BY month
            """)
    List<Map<String, Object>> selectMonthlySettlement(@Param("window") Window window);

    @Select(TRAJECTORIES + """
            SELECT w.district, SUM(w.area) AS area, SUM(w.hours) AS hours,
                   SUM(w.area) FILTER (WHERE w.hours IS NOT NULL) AS efficiency_area,
                   COUNT(*) FILTER (WHERE EXISTS (SELECT 1 FROM public.review_request rr
                              WHERE rr.trajectory_info_id = w.id)) AS review
            FROM work w GROUP BY w.district ORDER BY area DESC, w.district
            """)
    List<Map<String, Object>> selectDistricts(@Param("window") Window window);

    /** 作业单没有可靠的农机 ID 时，仅使用可唯一匹配的档案；模糊匹配不参与排名。 */
    @Select(TRAJECTORIES + """
            , unique_machines AS (
                SELECT phone_number, MIN(id) AS id
                FROM public.agricultural_machinery
                WHERE phone_number IS NOT NULL AND phone_number <> ''
                GROUP BY phone_number HAVING COUNT(*) = 1
            )
            SELECT COALESCE(NULLIF(am.name, ''), am.id) AS name, mt.name AS model,
                   SUM(w.area) AS area, SUM(w.hours) AS hours
            FROM work w JOIN unique_machines um ON um.phone_number = w.phone_number
            JOIN public.agricultural_machinery am ON am.id = um.id
            LEFT JOIN public.agricultural_machinery_type mt ON mt.id = am.type_id
            WHERE w.hours IS NOT NULL
            GROUP BY am.id, am.name, mt.name ORDER BY area DESC, am.id
            """)
    List<Map<String, Object>> selectMachineEfficiency(@Param("window") Window window);

    @Select(TRAJECTORIES + """
            SELECT operator_key, district, SUM(area) AS area, COUNT(*) AS tasks,
                   DENSE_RANK() OVER (ORDER BY operator_key) AS operator_number
            FROM work GROUP BY operator_key, district ORDER BY area DESC, operator_key, district
            """)
    List<Map<String, Object>> selectOperatorWorkload(@Param("window") Window window);

    @Select(TRAJECTORIES + """
            SELECT w.id, w.day::text AS day, w.district, w.operator_key,
                   COALESCE(ST_NPoints(tp.points), 0) AS point_count,
                   (SELECT COUNT(*) FROM public.trajectory_exclude te
                    WHERE te.trajectory_info_id = w.id) AS excluded
            FROM work w LEFT JOIN public.trajectory_points tp ON tp.trajectory_id = w.id
            ORDER BY w.start_time DESC, w.id
            """)
    List<Map<String, Object>> selectAnomalyOrders(@Param("window") Window window);

    @Select(TRAJECTORIES + """
            , correction_states AS (
                SELECT DISTINCT ON (ce.trajectory_id, ce.point_key) ce.trajectory_id, ce.action
                FROM public.trajectory_correction_event ce JOIN work w ON w.id = ce.trajectory_id
                ORDER BY ce.trajectory_id, ce.point_key, ce.id DESC
            )
            SELECT trajectory_id AS id, COUNT(*) FILTER (WHERE action = 'MARK') AS marked,
                   COUNT(*) FILTER (WHERE action = 'EXCLUDE') AS excluded
            FROM correction_states GROUP BY trajectory_id
            """)
    List<Map<String, Object>> selectCurrentCorrections(@Param("window") Window window);
}

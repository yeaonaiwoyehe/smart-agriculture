package com.agri.cms.system.mapper;

import com.agri.cms.system.domain.vo.LandRegionRow;
import com.agri.cms.system.domain.vo.TeamLeaderOption;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.apache.ibatis.annotations.Delete;

import java.util.List;

/**
 * 片区（田野通下的二级部门）增删改查与地块归片区。
 * 片区统一使用 sys_dept，和用户/地块数据权限共用一套口径。
 */
@Mapper
public interface RegionManageMapper {

    String REGION_COLUMNS = """
            d.dept_id AS "deptId", d.dept_name AS "deptName",
            COALESCE(d.leader, '') AS "leader", COALESCE(d.phone, '') AS "phone",
            d.order_num AS "orderNum", COALESCE(d.status, '0') AS "status",
            (SELECT COUNT(*) FROM public.land_plot p
              WHERE p.dept_id = d.dept_id AND p.is_deleted = 0) AS "plotCount",
            (SELECT COALESCE(SUM(p.land_area::double precision), 0) FROM public.land_plot p
              WHERE p.dept_id = d.dept_id AND p.is_deleted = 0) AS "plotArea",
            (SELECT COUNT(*) FROM public.sys_user u
              WHERE u.dept_id = d.dept_id AND COALESCE(u.del_flag, '0') = '0') AS "userCount"
            """;

    @Select("SELECT " + REGION_COLUMNS + """
            FROM public.sys_dept d
            WHERE d.parent_id = 200 AND COALESCE(d.del_flag, '0') = '0'
            ORDER BY d.order_num NULLS LAST, d.dept_id
            """)
      List<LandRegionRow> listRegions();

      /** 片区负责人可选项：仅 team_leader 角色的在岗账号，电话取账号手机号。 */
      @Select("""
              SELECT u.user_id AS "userId", u.nick_name AS "name", COALESCE(u.phonenumber, '') AS "phone",
                     COALESCE(d.dept_name, '') AS "deptName"
              FROM public.sys_user u
              JOIN public.sys_user_role ur ON ur.user_id = u.user_id
              JOIN public.sys_role r ON r.role_id = ur.role_id
              LEFT JOIN public.sys_dept d ON d.dept_id = u.dept_id
              WHERE COALESCE(u.del_flag, '0') = '0' AND COALESCE(u.status, '0') = '0'
                AND r.role_key = 'team_leader'
              ORDER BY u.dept_id NULLS LAST, u.user_id
              """)
      List<TeamLeaderOption> listTeamLeaders();

      @Select("""
              SELECT COUNT(*)
              FROM public.sys_user u
              JOIN public.sys_user_role ur ON ur.user_id = u.user_id
              JOIN public.sys_role r ON r.role_id = ur.role_id
              WHERE COALESCE(u.del_flag, '0') = '0' AND COALESCE(u.status, '0') = '0'
                AND r.role_key = 'team_leader'
                AND u.nick_name = #{leader} AND u.phonenumber = #{phone}
              """)
      long countTeamLeader(@Param("leader") String leader, @Param("phone") String phone);

    @Select("SELECT " + REGION_COLUMNS + """
            FROM public.sys_dept d
            WHERE d.dept_id = #{deptId} AND d.parent_id = 200 AND COALESCE(d.del_flag, '0') = '0'
            """)
    LandRegionRow selectRegion(@Param("deptId") Long deptId);

    @Select("""
            <script>
            SELECT COUNT(*) FROM public.sys_dept
            WHERE parent_id = 200 AND COALESCE(del_flag, '0') = '0'
              AND dept_name = #{deptName}
              <if test="excludeId != null">AND dept_id &lt;&gt; #{excludeId}</if>
            </script>
            """)
    long countRegionName(@Param("deptName") String deptName, @Param("excludeId") Long excludeId);

    @Select("SELECT nextval('public.sys_dept_dept_id_seq')")
    Long nextDeptId();

    @Insert("""
            INSERT INTO public.sys_dept
                (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email,
                 status, del_flag, create_by, create_time)
            VALUES
                (#{deptId}, 200, '0,200', #{deptName}, #{orderNum}, #{leader}, #{phone}, '',
                 #{status}, '0', #{createBy}, CURRENT_TIMESTAMP)
            """)
    int insertRegion(@Param("deptId") Long deptId, @Param("deptName") String deptName,
                     @Param("orderNum") Integer orderNum, @Param("leader") String leader,
                     @Param("phone") String phone, @Param("status") String status,
                     @Param("createBy") String createBy);

    @Update("""
            UPDATE public.sys_dept
               SET dept_name = #{deptName}, order_num = #{orderNum}, leader = #{leader},
                   phone = #{phone}, status = #{status},
                   update_by = #{updateBy}, update_time = CURRENT_TIMESTAMP
             WHERE dept_id = #{deptId} AND parent_id = 200 AND COALESCE(del_flag, '0') = '0'
            """)
    int updateRegion(@Param("deptId") Long deptId, @Param("deptName") String deptName,
                     @Param("orderNum") Integer orderNum, @Param("leader") String leader,
                     @Param("phone") String phone, @Param("status") String status,
                     @Param("updateBy") String updateBy);

    @Select("SELECT COUNT(*) FROM public.sys_dept WHERE parent_id = #{deptId} AND COALESCE(del_flag, '0') = '0'")
    long countChildRegions(@Param("deptId") Long deptId);

    @Select("SELECT COUNT(*) FROM public.land_plot WHERE dept_id = #{deptId} AND is_deleted = 0")
    long countRegionPlots(@Param("deptId") Long deptId);

    @Select("SELECT COUNT(*) FROM public.sys_user WHERE dept_id = #{deptId} AND COALESCE(del_flag, '0') = '0'")
    long countRegionUsers(@Param("deptId") Long deptId);

    @Delete("DELETE FROM public.sys_dept WHERE dept_id = #{deptId} AND parent_id = 200")
    int deleteRegion(@Param("deptId") Long deptId);

    @Select("""
            <script>
            SELECT id FROM public.land_plot
             WHERE is_deleted = 0 AND id IN
             <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
            </script>
            """)
    List<Long> existingPlotIds(@Param("ids") List<Long> ids);

    @Update("""
            <script>
            UPDATE public.land_plot
               SET dept_id = #{deptId}, update_by = #{updateBy}, update_time = CURRENT_TIMESTAMP
             WHERE is_deleted = 0 AND id IN
             <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
            </script>
            """)
    int assignPlots(@Param("ids") List<Long> ids, @Param("deptId") Long deptId,
                    @Param("updateBy") String updateBy);
}

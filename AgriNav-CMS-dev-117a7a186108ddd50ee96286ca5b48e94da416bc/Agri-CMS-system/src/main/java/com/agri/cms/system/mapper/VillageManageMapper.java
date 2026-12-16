package com.agri.cms.system.mapper;

import com.agri.cms.system.domain.vo.LandVillageRow;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 行政村字典（land_plot_group，group_type=VILLAGE）与地块归村。
 * 行政村与组织片区（sys_dept）是两套独立维度：一个村可跨片区，一个片区可含多个村。
 */
@Mapper
public interface VillageManageMapper {

    @Select("""
            SELECT g.group_code AS "code", g.group_name AS "name",
                   (SELECT COUNT(*) FROM public.land_plot_group_assignment a
                      JOIN public.land_plot lp ON lp.id = a.land_plot_id AND lp.is_deleted = 0
                     WHERE a.group_type = 'VILLAGE' AND a.group_code = g.group_code) AS "plotCount",
                   (SELECT COALESCE(SUM(lp.land_area::double precision), 0) FROM public.land_plot_group_assignment a
                      JOIN public.land_plot lp ON lp.id = a.land_plot_id AND lp.is_deleted = 0
                     WHERE a.group_type = 'VILLAGE' AND a.group_code = g.group_code) AS "area"
              FROM public.land_plot_group g
             WHERE g.group_type = 'VILLAGE'
             ORDER BY g.group_name
            """)
    List<LandVillageRow> listVillages();

    @Select("SELECT COUNT(*) FROM public.land_plot_group WHERE group_type = 'VILLAGE' AND group_name = #{name}")
    long countByName(@Param("name") String name);

    @Select("SELECT group_name FROM public.land_plot_group WHERE group_type = 'VILLAGE' AND group_code = #{code}")
    String villageName(@Param("code") String code);

    @Select("SELECT COUNT(*) FROM public.land_plot_group WHERE group_type = 'VILLAGE' AND group_code = #{code}")
    long countByCode(@Param("code") String code);

    @Select("""
            SELECT COALESCE(MAX(group_code::bigint), 130000000000)
              FROM public.land_plot_group
             WHERE group_type = 'VILLAGE' AND group_code ~ '^[0-9]{12}$'
            """)
    long maxCode();

    @Insert("""
            INSERT INTO public.land_plot_group (group_type, group_code, group_name, create_by)
            VALUES ('VILLAGE', #{code}, #{name}, #{createBy})
            """)
    int insertVillage(@Param("code") String code, @Param("name") String name, @Param("createBy") String createBy);

    @Insert("""
            INSERT INTO public.land_plot_group_assignment (land_plot_id, group_type, group_code, update_by)
            VALUES (#{plotId}, 'VILLAGE', #{code}, #{updateBy})
            ON CONFLICT (land_plot_id, group_type) DO UPDATE
               SET group_code = EXCLUDED.group_code,
                   update_by = EXCLUDED.update_by,
                   update_time = CURRENT_TIMESTAMP
            """)
    int assignVillage(@Param("plotId") Long plotId, @Param("code") String code, @Param("updateBy") String updateBy);

    @Delete("DELETE FROM public.land_plot_group_assignment WHERE land_plot_id = #{plotId} AND group_type = 'VILLAGE'")
    int unassignVillage(@Param("plotId") Long plotId);
}

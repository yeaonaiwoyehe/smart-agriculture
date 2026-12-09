package com.agri.cms.system.mapper;

import com.agri.cms.system.service.LandPlotWorkDefaultsService.Defaults;
import com.baomidou.dynamic.datasource.annotation.DS;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@DS("pg")
public interface LandPlotWorkDefaultsMapper {
    @Select("""
            <script>
            SELECT id FROM public.land_plot
            WHERE id=#{id} AND is_deleted=0
            <if test="creator != null">AND create_by=#{creator}</if>
            <if test="lock">FOR UPDATE</if>
            </script>
            """)
    Long editablePlot(@Param("id") long id, @Param("creator") String creator, @Param("lock") boolean lock);

    @Select("SELECT to_regclass('public.land_plot_work_defaults') IS NOT NULL")
    boolean hasDefaultsTable();

    @Select("""
            SELECT unit_price, width_cm, quality_requirement
            FROM public.land_plot_work_defaults WHERE plot_id=#{id}
            """)
    Defaults find(@Param("id") long id);

    @Insert("""
            INSERT INTO public.land_plot_work_defaults
                (plot_id, unit_price, width_cm, quality_requirement, update_by, update_time)
            VALUES (#{id}, #{defaults.unitPrice}, #{defaults.widthCm}, #{defaults.qualityRequirement},
                #{actor}, CURRENT_TIMESTAMP)
            ON CONFLICT (plot_id) DO UPDATE SET unit_price=EXCLUDED.unit_price, width_cm=EXCLUDED.width_cm,
                quality_requirement=EXCLUDED.quality_requirement, update_by=EXCLUDED.update_by,
                update_time=EXCLUDED.update_time
            """)
    int save(@Param("id") long id, @Param("defaults") Defaults defaults, @Param("actor") String actor);
}

package com.agri.cms.system.mapper;

import com.agri.cms.system.service.merge.LandPlotMergeModels.*;
import com.baomidou.dynamic.datasource.annotation.DS;
import org.apache.ibatis.annotations.*;
import java.util.List;

@DS("pg")
public interface LandPlotMergeMapper {
    Calculation calculate(@Param("first") long first, @Param("second") long second, @Param("groups") boolean groups);
    int insertMerged(@Param("source") long source, @Param("id") long id, @Param("name") String name,
                     @Param("calculation") Calculation calculation, @Param("actor") String actor, @Param("dept") boolean dept);
    List<String> exclusions(@Param("first") long first, @Param("second") long second);
    int recordSource(@Param("source") long source, @Param("merged") long merged, @Param("actor") String actor);
    List<History> history(@Param("id") long id, @Param("creator") String creator);
    @Select("SELECT to_regclass('public.land_plot_merge_source') IS NOT NULL")
    boolean hasTable();
    @Select("SELECT EXISTS(SELECT 1 FROM public.land_plot_merge_source WHERE source_id=#{id})")
    boolean isMergedSource(@Param("id") long id);
    @Select("SELECT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema='public' AND table_name='land_plot' AND column_name='dept_id')")
    boolean hasDeptColumn();
}

package com.agri.cms.system.mapper;

import com.agri.cms.system.service.split.LandPlotSplitModels.Piece;
import com.agri.cms.system.service.split.LandPlotSplitModels.Source;
import com.baomidou.dynamic.datasource.annotation.DS;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.util.List;

@DS("pg")
public interface LandPlotSplitMapper {
    Source source(@Param("id") long id, @Param("creator") String creator, @Param("lock") boolean lock);
    List<Piece> cut(@Param("id") long id, @Param("line") String line);
    boolean hasOpenWork(@Param("id") long id);
    int insertChild(@Param("parent") long parent, @Param("id") long id,
                    @Param("suffix") String suffix, @Param("piece") Piece piece, @Param("actor") String actor);
    List<String> getExclusionPieces(@Param("parent") long parent, @Param("child") long child);
    int insertExclusion(@Param("child") long child, @Param("id") long id, @Param("wkt") String wkt);
    int copyGroups(@Param("parent") long parent, @Param("child") long child, @Param("actor") String actor);
    int retireParent(@Param("id") long id, @Param("actor") String actor);
    int retireBoundary(@Param("id") long id);
    int recordSplit(@Param("parent") long parent, @Param("first") long first,
                    @Param("second") long second, @Param("actor") String actor);

    @Select("SELECT to_regclass('public.land_plot_split') IS NOT NULL")
    boolean hasSplitTable();

    @Select("SELECT to_regclass('public.land_plot_group_assignment') IS NOT NULL")
    boolean hasGroupsTable();

    @Select("SELECT EXISTS(SELECT 1 FROM public.land_plot_split WHERE parent_id=#{id})")
    boolean isSplitParent(@Param("id") long id);
}

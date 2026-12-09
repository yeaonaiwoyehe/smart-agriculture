package com.agri.cms.system.mapper;

import com.agri.cms.system.service.boundary.LandPlotBoundaryEditModels.Candidate;
import com.agri.cms.system.service.boundary.LandPlotBoundaryEditModels.Source;
import com.agri.cms.system.service.boundary.LandPlotBoundaryEditModels.Version;
import com.baomidou.dynamic.datasource.annotation.DS;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;
import java.util.List;

@DS("pg")
public interface LandPlotBoundaryEditMapper {
    Source source(@Param("id") long id, @Param("creator") String creator, @Param("lock") boolean lock);
    Candidate calculate(@Param("id") long id, @Param("wkt") String wkt);
    List<Version> versions(@Param("id") long id, @Param("before") Long before);
    int updateBoundary(@Param("id") long id, @Param("wkt") String wkt,
                       @Param("areaMu") BigDecimal areaMu, @Param("actor") String actor);
    int insertBoundaryIndex(@Param("plotId") long plotId, @Param("indexId") long indexId);

    @Select("""
            SELECT to_regclass('public.land_plot_boundary_version') IS NOT NULL
              AND EXISTS (SELECT 1 FROM pg_trigger WHERE tgrelid='public.land_plot'::regclass
                          AND tgname='land_plot_record_boundary_version' AND tgenabled <> 'D')
            """)
    boolean hasVersionTable();
}

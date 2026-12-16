package com.agri.cms.system.mapper;

import com.agri.cms.system.domain.LandPlot;
import com.agri.cms.system.domain.vo.HeatmapDataVO;
import com.agri.cms.system.domain.vo.LandLedgerDistrict;
import com.agri.cms.system.domain.vo.LandLedgerGroupStat;
import com.agri.cms.system.domain.vo.LandLedgerRow;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;


import java.util.List;
import java.util.Map;

/**
 * @author mfr
 * @since 2024/10/22
 */
@Mapper
public interface LandPlotMapper extends BaseMapper<LandPlot> {

    @Select("SELECT id,land_name,is_deleted FROM public.land_plot WHERE id=#{id} FOR SHARE")
    LandPlot lockForWork(@Param("id") long id);

    @Select("SELECT to_regclass('public.land_plot_demo_profile') IS NOT NULL")
    boolean hasDemoProfiles();

    IPage<LandLedgerRow> selectLedgerPage(Page<LandLedgerRow> page, @Param("creator") String creator,
                                         @Param("keyword") String keyword, @Param("district") String district,
                                         @Param("village") String village,
                                         @Param("codes") boolean codes, @Param("profiles") boolean profiles,
                                         @Param("fullScope") boolean fullScope, @Param("deptId") Long deptId);

    /** 当前筛选条件（关键字/片区/行政村）下的地块数、面积、编码与演示状态汇总 */
    Map<String, Object> selectLedgerTotals(@Param("creator") String creator,
                                           @Param("keyword") String keyword,
                                           @Param("district") String district,
                                           @Param("village") String village,
                                           @Param("codes") boolean codes, @Param("profiles") boolean profiles,
                                           @Param("fullScope") boolean fullScope, @Param("deptId") Long deptId);

    /** 当前账号可见地块按行政村聚合（筛选项与统计） */
    List<LandLedgerGroupStat> selectLedgerVillageStats(@Param("creator") String creator,
                                                        @Param("fullScope") boolean fullScope,
                                                        @Param("deptId") Long deptId);

    /** 当前账号可见地块按片区（部门）聚合（筛选项与统计） */
    List<LandLedgerGroupStat> selectLedgerDistrictStats(@Param("creator") String creator,
                                                         @Param("fullScope") boolean fullScope,
                                                         @Param("deptId") Long deptId);

    List<LandLedgerDistrict> summarizeLedger(@Param("creator") String creator,
                                              @Param("codes") boolean codes, @Param("profiles") boolean profiles,
                                              @Param("fullScope") boolean fullScope, @Param("deptId") Long deptId);

    List<LandPlot> queryByConditions(Map<String, Object> conditions);

    Long countByConditions(Map<String, Object> conditions);

    String queryBoundaryByLocation(String location);

    List<String> queryPointByLocation(String location);

    @MapKey("id")
    List<HeatmapDataVO> queryHeatmapData();

    @Select("SELECT SUM(land_area) FROM land_plot WHERE is_deleted != 1")
    Float sumLandArea();

    void subtractArea(Long landPlotId, Float area);

    @Select("SELECT DISTINCT create_by FROM land_plot")
    IPage<String> selectUserIdsPage(Page<?> page);
}

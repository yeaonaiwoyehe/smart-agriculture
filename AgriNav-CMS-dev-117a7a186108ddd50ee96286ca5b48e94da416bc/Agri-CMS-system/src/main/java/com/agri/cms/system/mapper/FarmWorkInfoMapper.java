package com.agri.cms.system.mapper;

import com.agri.cms.system.domain.FarmWork;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;

/**
 * @author 姚锦伦
 */

@Mapper
public interface FarmWorkInfoMapper extends BaseMapper<FarmWork> {

    /**
     * 按该农活下所有已归档作业单的 GPS 核算面积合计，回写 farm_work.actual_area。
     * 计划面积 area 不动，两者分开：计划来自地块台账，实际来自核算结果。
     * 无已归档作业单时合计为 0（不是把计划面积当成实际面积）。
     *
     * @param farmWorkId 农活 ID
     * @return 回写后的实际面积；农活不存在时返回 null
     */
    @Select("""
        UPDATE public.farm_work f
           SET actual_area = COALESCE((SELECT SUM(t.area) FROM public.trajectory_info t
                                        WHERE t.farm_work_id = #{farmWorkId} AND t.area IS NOT NULL), 0),
               update_time = now()
         WHERE f.id = #{farmWorkId}
        RETURNING f.actual_area
        """)
    @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
    BigDecimal rollupActualArea(@Param("farmWorkId") String farmWorkId);
}

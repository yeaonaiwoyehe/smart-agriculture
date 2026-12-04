package com.agri.cms.system.mapper;

import com.agri.cms.system.domain.TrajectoryInfo;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.math.BigDecimal;

/**
 * @author 姚锦伦
 */
@DS("pg")
public interface TrajectoryInfoMapper extends BaseMapper<TrajectoryInfo> {
    @Select("SELECT * FROM public.trajectory_info WHERE trajectory_info_id = #{id} FOR UPDATE")
    TrajectoryInfo lockForArchive(@Param("id") String id);

    @Select(value = """
        UPDATE public.trajectory_info SET area = #{area}
        WHERE trajectory_info_id = #{id} AND status = 1 AND area IS NULL
        RETURNING area
        """, affectData = true)
    @Options(flushCache = Options.FlushCachePolicy.TRUE, useCache = false)
    BigDecimal recordArchivedArea(@Param("id") String id, @Param("area") BigDecimal area);
}

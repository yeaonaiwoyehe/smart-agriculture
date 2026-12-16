package com.agri.cms.system.mapper;

import com.agri.cms.system.domain.AgriculturalMachinery;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * @author 姚锦伦
 */
public interface AgriculturalMachineryInfoMapper extends BaseMapper<AgriculturalMachinery> {

    /** 农机被派单引用的次数；有派单历史的农机禁止物理删除，只能下架保留历史。 */
    @Select("SELECT COUNT(*) FROM public.work_dispatch WHERE machine_id = #{id}")
    long countDispatchesByMachineId(@Param("id") String id);
}

package com.agri.cms.system.service.impl;

import com.agri.cms.system.domain.FieldWork;
import com.agri.cms.system.domain.WorkType;
import com.agri.cms.system.mapper.FieldWorkMapper;
import com.agri.cms.system.mapper.WorkTypeMapper;
import com.agri.cms.system.service.WorkTypeService;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * @author 姚锦伦
 */
@Service
public class WorkTypeServiceImpl extends ServiceImpl<WorkTypeMapper, WorkType> implements WorkTypeService {
    @Autowired
    private WorkTypeMapper workTypeMapper;

    @Autowired
    private FieldWorkMapper fieldWorkMapper;

    @Override
    public String getNameById(Long id) {
        if (id == null) {
            return null;
        }
        WorkType workType = workTypeMapper.selectById(id);
        if (workType != null) {
            return workType.getWorkName();
        }
        // 兼容两套作业类型 ID：新增任务表单的选项来自 work 表（4001~4006 耕地/旋耕/…），
        // 而 work_type（2001~2006 深翻耕地/旋耕整地/…）是另一套字典。
        // 原实现只查 work_type，遇到 4001~4006 会返回 null，导致任务列表 500（NPE）。
        FieldWork fieldWork = fieldWorkMapper.selectById(id);
        return fieldWork == null ? null : fieldWork.getWorkName();
    }
}

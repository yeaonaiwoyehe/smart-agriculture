package com.agri.cms.system.service;

import com.agri.cms.common.core.domain.entity.SysUser;
import com.agri.cms.common.utils.StringUtils;
import com.agri.cms.system.mapper.SysUserMapper;
import com.baomidou.dynamic.datasource.annotation.DS;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 数据范围支撑服务。
 *
 * 显式走主库 master（MySQL）按片区部门查询人员。业务 Service 多在 pg 数据源，
 * 若不加 @DS，内层调用会复用外层 ThreadLocal 的 pg，导致在 PG 里查不到 sys_user。
 * 类级 @DS 会在进入本类方法时切到 master、返回后恢复外层数据源。
 *
 * @author agrinav
 */
@Service
@DS("master")
public class DataScopeService {

    private final SysUserMapper userMapper;

    public DataScopeService(SysUserMapper userMapper) {
        this.userMapper = userMapper;
    }

    /**
     * 查询某片区部门（含子部门）下的全部用户。
     */
    public List<SysUser> listByDept(Long deptId) {
        if (deptId == null) {
            return Collections.emptyList();
        }
        SysUser query = new SysUser();
        query.setDeptId(deptId);
        return userMapper.selectUserList(query);
    }

    /**
     * 本片区人员的用户 ID 字符串集合（用于匹配 assignee_id 等字段）。
     */
    public List<String> listUserIdsByDept(Long deptId) {
        return listByDept(deptId).stream()
                .map(u -> String.valueOf(u.getUserId()))
                .collect(Collectors.toList());
    }

    /**
     * 本片区人员的手机号集合（用于匹配 phone_number 字段）。
     */
    public List<String> listPhonesByDept(Long deptId) {
        return listByDept(deptId).stream()
                .map(SysUser::getPhonenumber)
                .filter(StringUtils::hasText)
                .collect(Collectors.toList());
    }
}

package com.agri.cms.system.mapper;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Set;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.apache.ibatis.annotations.Param;
import com.agri.cms.common.core.domain.entity.SysUser;
import org.apache.ibatis.annotations.Select;

/**
 * 用户表 数据层
 *
 * @author ruoyi
 */
public interface SysUserMapper {
    /**
     * 根据条件分页查询用户列表
     *
     * @param sysUser 用户信息
     * @return 用户信息集合信息
     */
    public List<SysUser> selectUserList(SysUser sysUser);

    /**
     * 根据条件分页查询已配用户角色列表
     *
     * @param user 用户信息
     * @return 用户信息集合信息
     */
    public List<SysUser> selectAllocatedList(SysUser user);

    /**
     * 根据条件分页查询未分配用户角色列表
     *
     * @param user 用户信息
     * @return 用户信息集合信息
     */
    public List<SysUser> selectUnallocatedList(SysUser user);

    /**
     * 通过用户名查询用户
     *
     * @param userName 用户名
     * @return 用户对象信息
     */
    public SysUser selectUserByUserName(String userName);

    /**
     * 通过用户ID查询用户
     *
     * @param userId 用户ID
     * @return 用户对象信息
     */
    public SysUser selectUserById(Long userId);

    /** 派单事务内锁定账号，避免与启停或调整片区交叉执行。 */
    SysUser selectAssigneeForUpdate(@Param("userId") Long userId);

    /**
     * 新增用户信息
     *
     * @param user 用户信息
     * @return 结果
     */
    public int insertUser(SysUser user);

    /**
     * 修改用户信息
     *
     * @param user 用户信息
     * @return 结果
     */
    public int updateUser(SysUser user);

    /**
     * 修改用户头像
     *
     * @param userName 用户名
     * @param avatar   头像地址
     * @return 结果
     */
    public int updateUserAvatar(@Param("userName") String userName, @Param("avatar") String avatar);

    public int updateUserNickname(@Param("userName") String userName, @Param("nickName") String nickName);

    /**
     * 重置用户密码
     *
     * @param userName 用户名
     * @param password 密码
     * @return 结果
     */
    public int resetUserPwd(@Param("userName") String userName, @Param("password") String password);

    /**
     * 通过用户ID删除用户
     *
     * @param userId 用户ID
     * @return 结果
     */
    public int deleteUserById(Long userId);

    /**
     * 批量删除用户信息
     *
     * @param userIds 需要删除的用户ID
     * @return 结果
     */
    public int deleteUserByIds(Long[] userIds);

    /**
     * 校验用户名称是否唯一
     *
     * @param userName 用户名称
     * @return 结果
     */
    public SysUser checkUserNameUnique(String userName);

    /**
     * 校验手机号码是否唯一
     *
     * @param phonenumber 手机号码
     * @return 结果
     */
    public SysUser checkPhoneUnique(String phonenumber);

    /**
     * 校验email是否唯一
     *
     * @param email 用户邮箱
     * @return 结果
     */
    public SysUser checkEmailUnique(String email);

    /**
     * 根据手机号查询用户信息
     *
     * @param phoneNumber
     * @return
     */
    SysUser selectUserByPhoneNumber(String phoneNumber);

    // 原实现 @Select("... WHERE status != 1") 在 PostgreSQL 上报
    // "operator does not exist: character <> integer"（status 是 char(1)），
    // 导致运营总览「用户活跃率」加载失败。改为字符串常量比较，并同时排除已删除用户。
    @Select("SELECT COUNT(*) FROM sys_user WHERE del_flag = '0' AND status = '0'")
    int selectCount(LambdaQueryWrapper<SysUser> queryWrapper);

    List<String> selectDepartmentNameById(Long deptId);

    void deleteByUsername(String username);

    @Select("select count(*) from sys_user where create_time between #{startTime} and #{endTime} ")
    Long getRegisterCountBetween(@Param("startTime") LocalDateTime startTime, @Param("endTime") LocalDateTime endTime);

    @Select("select count(*) from sys_user where create_time >= CURRENT_DATE and create_time < CURRENT_DATE + 1")
    Long getRegisterCount();

    /**
     * 根据用户ID列表批量查询用户
     * @author 李鸿麟
     * @param userIds 用户ID列表
     * @return 用户列表
     */
    List<SysUser> selectUsersByIds(@Param("userIds") List<String> userIds);
}

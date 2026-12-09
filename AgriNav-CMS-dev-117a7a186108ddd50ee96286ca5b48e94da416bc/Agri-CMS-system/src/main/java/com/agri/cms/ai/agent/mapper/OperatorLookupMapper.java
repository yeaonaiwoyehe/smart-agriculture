package com.agri.cms.ai.agent.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 机手姓名 → 账号 的查询（供「查某个人的任务」使用）。
 *
 * 只做姓名解析，不返回敏感字段；权限判定与数据范围由调用方负责。
 *
 * @author agrinav
 */
@Mapper
public interface OperatorLookupMapper {

    /** 精确匹配登录名或昵称 */
    @Select("select user_id, user_name, nick_name, phonenumber, dept_id "
            + "from sys_user "
            + "where del_flag = '0' and status = '0' and (nick_name = #{name} or user_name = #{name})")
    List<Map<String, Object>> findExact(@Param("name") String name);

    /**
     * 模糊匹配：昵称、登录名、手机号都参与，便于用户只记得「2387」这类编号片段。
     */
    @Select("select user_id, user_name, nick_name, phonenumber, dept_id "
            + "from sys_user "
            + "where del_flag = '0' and status = '0' "
            + "  and (nick_name like '%' || #{name} || '%' "
            + "       or user_name like '%' || #{name} || '%' "
            + "       or phonenumber like '%' || #{name} || '%') "
            + "order by user_id limit 6")
    List<Map<String, Object>> findLike(@Param("name") String name);
}

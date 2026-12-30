package com.agri.cms.system.mapper;

import com.baomidou.dynamic.datasource.annotation.DS;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/** 轨迹使用登录账号作为机手标识。账号 ID 必须完整转换，PostgreSQL 的 CHAR 默认只有一位。 */
@Mapper
@DS("master")
public interface ReportOperatorMapper {
    @Select("""
            <script>
            SELECT CAST(u.user_id AS VARCHAR) AS account_id, u.user_name AS phone_number,
                   u.nick_name, (SELECT COUNT(*) FROM sys_user x
                     WHERE x.del_flag = '0' AND x.user_name = u.user_name) AS phone_matches
            FROM sys_user u WHERE u.del_flag = '0' AND (
                <if test="!ids.isEmpty()">
                    <!-- PostgreSQL：user_id 是 bigint，ids 是字符串参数，不显式转型会报
                         "operator does not exist: bigint = character varying" -->
                    CAST(u.user_id AS VARCHAR) IN
                    <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
                </if>
                <if test="!phones.isEmpty()">
                    <if test="!ids.isEmpty()"> OR </if>
                    u.user_name IN
                    <foreach collection="phones" item="phone" open="(" separator="," close=")">#{phone}</foreach>
                </if>
            )
            </script>
            """)
    List<Map<String, Object>> resolve(@Param("ids") List<String> ids, @Param("phones") List<String> phones);
}

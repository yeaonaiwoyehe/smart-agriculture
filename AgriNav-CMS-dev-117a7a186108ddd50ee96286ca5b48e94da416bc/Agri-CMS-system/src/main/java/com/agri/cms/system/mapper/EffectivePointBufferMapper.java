package com.agri.cms.system.mapper;

import com.agri.cms.system.domain.EffectivePointBuffer;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 实时有效作业点暂存表 Mapper
 *
 * @author AgriNav
 */
public interface EffectivePointBufferMapper extends BaseMapper<EffectivePointBuffer> {
    String WORK_ORDER_POINTS = """
        SELECT id, phone_number, plot_id, work_type, width, longitude, latitude, device_time
        FROM public.effective_point_buffer
        WHERE phone_number = #{phone} AND plot_id = #{plotId} AND work_type = #{workType}
          AND width = #{width} AND device_time BETWEEN #{start} AND #{end}
        """;

    @Select(WORK_ORDER_POINTS + "ORDER BY device_time, id LIMIT #{limit} FOR UPDATE")
    List<EffectivePointBuffer> lockWorkOrderPoints(
            @Param("phone") String phone, @Param("plotId") Long plotId, @Param("workType") int workType,
            @Param("width") int width, @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
            @Param("limit") int limit);

    @Select(WORK_ORDER_POINTS + "ORDER BY device_time DESC, id DESC LIMIT #{limit}")
    List<EffectivePointBuffer> recentWorkOrderPoints(
            @Param("phone") String phone, @Param("plotId") Long plotId, @Param("workType") int workType,
            @Param("width") int width, @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
            @Param("limit") int limit);
}

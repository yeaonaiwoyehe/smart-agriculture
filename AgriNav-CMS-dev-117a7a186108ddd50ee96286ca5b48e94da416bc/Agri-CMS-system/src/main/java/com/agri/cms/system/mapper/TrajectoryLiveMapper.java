package com.agri.cms.system.mapper;

import com.agri.cms.system.domain.vo.LiveMonitorRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 实时作业监控与手机端定位上报的读模型。
 * 只做只读查询；写入沿用 effective_point_buffer（与车载终端同一张暂存表）。
 */
@Mapper
public interface TrajectoryLiveMapper {

    /**
     * 判断某个坐标是否落在指定地块边界内（真实的 PostGIS 判定，不做外接矩形近似）。
     * 地块无边界数据时返回 0，由调用方按“无法校验”处理。
     */
    @Select("""
            SELECT count(1) FROM public.land_plot
             WHERE id = #{plotId}
               AND is_deleted = 0
               AND boundary IS NOT NULL
               AND ST_Contains(boundary, ST_SetSRID(ST_MakePoint(#{longitude}, #{latitude}), 4326))
            """)
    int countPointInPlot(@Param("plotId") Long plotId,
                         @Param("longitude") double longitude,
                         @Param("latitude") double latitude);

    /**
     * 地块是否配置了有效边界。没有边界时无法做界内校验，上报按“未校验”放行并如实标注。
     */
    @Select("""
            SELECT count(1) FROM public.land_plot
             WHERE id = #{plotId} AND is_deleted = 0 AND boundary IS NOT NULL
            """)
    int countPlotBoundary(@Param("plotId") Long plotId);

    /**
     * 在作业中的作业单（status=0 且未归档）及其最新暂存点。
     * phone 为空表示全量（管理员/队长），非空只查该终端（机手本人）。
     */
    @Select("""
            SELECT t.trajectory_info_id AS "trajectoryId",
                   t.phone_number       AS "phoneNumber",
                   u.nick_name          AS "operatorName",
                   t.work_type          AS "workType",
                   t.plot_id            AS "plotId",
                   p.land_name          AS "plotName",
                   t.width              AS "width",
                   t.start_time         AS "startTime",
                   lp.longitude         AS "longitude",
                   lp.latitude          AS "latitude",
                   lp.device_time       AS "lastTime",
                   COALESCE(lp.cnt, 0)  AS "pointCount"
              FROM public.trajectory_info t
              LEFT JOIN public.land_plot p ON p.id = t.plot_id
              LEFT JOIN public.sys_user u ON u.user_name = t.phone_number
              LEFT JOIN LATERAL (
                    SELECT b.longitude, b.latitude, b.device_time, count(*) OVER () AS cnt
                      FROM public.effective_point_buffer b
                     WHERE b.phone_number = t.phone_number
                       AND b.plot_id = t.plot_id
                       AND (t.start_time IS NULL OR b.device_time >= t.start_time)
                     ORDER BY b.device_time DESC
                     LIMIT 1
                   ) lp ON TRUE
             WHERE t.status = 0
               AND t.area IS NULL
               AND COALESCE(t.paused, false) = false
               AND (CAST(#{phone,jdbcType=VARCHAR} AS varchar) IS NULL OR t.phone_number = #{phone})
             ORDER BY lp.device_time DESC NULLS LAST, t.start_time DESC NULLS LAST
            """)
    List<LiveMonitorRow> listWorkingOrders(@Param("phone") String phone);
}

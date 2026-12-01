package com.agri.cms.system.mapper;

import com.baomidou.dynamic.datasource.annotation.DS;
import org.apache.ibatis.annotations.*;

import java.time.OffsetDateTime;
import java.util.List;

@Mapper
@DS("pg")
public interface TrajectoryCorrectionMapper {
    record Event(String id, String requestId, String pointKey, double longitude, double latitude,
                 String pointTime, String action, String reason, String actorId, OffsetDateTime createdAt) { }
    record PointState(String pointKey, String action) { }

    String EVENT_COLUMNS = "id::text AS id, request_id::text AS request_id, point_key, longitude, latitude,"
            + " point_time, action, reason, actor_id::text AS actor_id, created_at";

    @Select("SELECT to_regclass('public.trajectory_correction_event') IS NOT NULL")
    boolean tableAvailable();

    @Select("""
            SELECT trajectory_info_id FROM public.trajectory_info WHERE trajectory_info_id=#{trajectoryId}
              AND (status IS NULL OR status<>2)
              AND (#{admin} OR created_by=#{actorId} OR phone_number=#{phone})
              FOR UPDATE
            """)
    String lockOrder(@Param("trajectoryId") String trajectoryId, @Param("admin") boolean admin,
                     @Param("actorId") String actorId, @Param("phone") String phone);

    @Insert("""
            INSERT INTO public.trajectory_correction_event
              (trajectory_id, request_id, point_key, longitude, latitude, point_time, action, reason, actor_id)
            VALUES (#{trajectoryId}, CAST(#{requestId} AS uuid), #{pointKey}, #{longitude}, #{latitude},
              #{pointTime}, #{action}, #{reason}, #{actorId})
            ON CONFLICT (trajectory_id, request_id) DO NOTHING
            """)
    int append(@Param("trajectoryId") String trajectoryId, @Param("requestId") String requestId,
               @Param("pointKey") String pointKey, @Param("longitude") double longitude,
               @Param("latitude") double latitude, @Param("pointTime") String pointTime,
               @Param("action") String action, @Param("reason") String reason, @Param("actorId") long actorId);

    @Select("SELECT " + EVENT_COLUMNS + " FROM public.trajectory_correction_event "
            + "WHERE trajectory_id=#{trajectoryId} AND request_id=CAST(#{requestId} AS uuid)")
    Event event(@Param("trajectoryId") String trajectoryId, @Param("requestId") String requestId);

    @Select("SELECT action FROM public.trajectory_correction_event "
            + "WHERE trajectory_id=#{trajectoryId} AND point_key=#{pointKey} ORDER BY id DESC LIMIT 1")
    String currentAction(@Param("trajectoryId") String trajectoryId, @Param("pointKey") String pointKey);

    @Select("""
            SELECT DISTINCT ON (point_key) point_key, action
              FROM public.trajectory_correction_event WHERE trajectory_id=#{trajectoryId}
              ORDER BY point_key, id DESC
            """)
    List<PointState> states(@Param("trajectoryId") String trajectoryId);

    @Select("SELECT " + EVENT_COLUMNS + " FROM public.trajectory_correction_event "
            + "WHERE trajectory_id=#{trajectoryId} AND id<#{before} ORDER BY id DESC LIMIT 101")
    List<Event> history(@Param("trajectoryId") String trajectoryId, @Param("before") long before);
}

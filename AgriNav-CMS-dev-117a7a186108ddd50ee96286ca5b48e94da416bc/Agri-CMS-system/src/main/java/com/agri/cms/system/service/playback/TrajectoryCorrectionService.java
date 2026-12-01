package com.agri.cms.system.service.playback;

import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.system.mapper.TrajectoryCorrectionMapper;
import com.agri.cms.system.mapper.TrajectoryCorrectionMapper.Event;
import com.agri.cms.system.service.boundary.BoundaryCoordinates;
import com.baomidou.dynamic.datasource.annotation.DS;
import com.baomidou.dynamic.datasource.annotation.DSTransactional;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

import static com.agri.cms.system.service.playback.PlaybackModels.*;

@Service
@DS("pg")
public class TrajectoryCorrectionService {
    public enum Action { MARK, EXCLUDE, RESTORE }
    public record PointInput(Double longitude, Double latitude, String time) { }
    public record Request(String requestId, Action action, String reason, PointInput point) { }
    public record ReviewPoint(Point point, Action action) { }
    public record ReviewTrack(String trajectoryId, String plotId, List<List<ReviewPoint>> archiveSegments,
                              List<List<Point>> correctedSegments, int excludedCount, List<String> warnings) { }
    public record History(List<Event> events, String nextBefore) { }

    private final TrajectoryPlaybackService playback;
    private final TrajectoryCorrectionMapper corrections;

    public TrajectoryCorrectionService(TrajectoryPlaybackService playback, TrajectoryCorrectionMapper corrections) {
        this.playback = playback;
        this.corrections = corrections;
    }

    @DSTransactional(rollbackFor = Exception.class)
    public Event apply(String trajectoryId, Request request, Actor actor) {
        authenticate(actor);
        if (request == null || request.action() == null || request.point() == null)
            throw new ServiceException("请指定操作和归档轨迹点");
        String requestId = uuid(request.requestId());
        String reason = request.reason() == null ? "" : request.reason().strip();
        if (reason.isEmpty() || reason.length() > 500)
            throw new ServiceException("请填写1至500字的修正原因");
        Point point = validatePoint(request.point());
        String key = key(point);
        playback.requireOrder(trajectoryId, actor);
        ensureTable();
        if (corrections.lockOrder(trajectoryId, actor.admin(), Long.toString(actor.userId()), actor.phone()) == null)
            throw new ServiceException("作业单不存在或无权访问", 403);
        Event previous = corrections.event(trajectoryId, requestId);
        if (previous != null) return verifyReplay(previous, request, actor, key, reason);
        Track track = requireTrack(archive(trajectoryId, actor));
        if (track.segments().stream().flatMap(List::stream).noneMatch(point::equals))
            throw new ServiceException("归档中没有对应的轨迹点，请刷新回放后重试", 409);
        if (request.action() == Action.MARK && Action.EXCLUDE.name().equals(corrections.currentAction(trajectoryId, key)))
            throw new ServiceException("此点已剔除，请先恢复后再标记", 409);
        // 事务内串行记录同一作业单的操作，重复提交同一个请求标识只保留一条日志。
        corrections.append(trajectoryId, requestId, key, point.longitude(), point.latitude(), point.time(),
                request.action().name(), reason, actor.userId());
        return verifyReplay(corrections.event(trajectoryId, requestId), request, actor, key, reason);
    }

    private Event verifyReplay(Event saved, Request request, Actor actor, String key, String reason) {
        if (saved == null) throw new ServiceException("无法读取修正日志");
        if (!saved.actorId().equals(Long.toString(actor.userId())) || !saved.pointKey().equals(key)
                || !saved.action().equals(request.action().name()) || !saved.reason().equals(reason))
            throw new ServiceException("请求标识已用于其他操作，请使用新的请求标识", 409);
        return saved;
    }

    public ReviewTrack review(String trajectoryId, Actor actor) {
        Result replay = archive(trajectoryId, actor);
        Track track = requireTrack(replay);
        ensureTable();
        Map<String, Action> states = new HashMap<>();
        for (var state : corrections.states(trajectoryId)) states.put(state.pointKey(), Action.valueOf(state.action()));
        List<List<ReviewPoint>> archiveSegments = new ArrayList<>();
        List<List<Point>> correctedSegments = new ArrayList<>();
        int excluded = 0;
        for (List<Point> segment : track.segments()) {
            List<ReviewPoint> original = new ArrayList<>();
            List<Point> kept = new ArrayList<>();
            for (Point point : segment) {
                Action action = states.get(key(point));
                original.add(new ReviewPoint(point, action));
                if (action == Action.EXCLUDE) {
                    excluded++;
                    if (!kept.isEmpty()) correctedSegments.add(kept);
                    kept = new ArrayList<>();
                } else {
                    kept.add(point);
                }
            }
            if (!kept.isEmpty()) correctedSegments.add(kept);
            archiveSegments.add(original);
        }
        return new ReviewTrack(trajectoryId, track.plotId(), archiveSegments, correctedSegments, excluded, replay.warnings());
    }

    public History history(String trajectoryId, Long before, Actor actor) {
        playback.requireOrder(trajectoryId, actor);
        if (before != null && before <= 0) throw new ServiceException("日志游标必须为正数");
        ensureTable();
        List<Event> page = corrections.history(trajectoryId, before == null ? Long.MAX_VALUE : before);
        if (page.size() <= 100) return new History(page, null);
        return new History(List.copyOf(page.subList(0, 100)), page.get(99).id());
    }

    private Result archive(String id, Actor actor) {
        authenticate(actor);
        if (id == null || id.isBlank()) throw new ServiceException("请指定有效作业单号");
        return playback.query(new Query("EFFECTIVE", id, null, null, null), actor);
    }

    private Track requireTrack(Result replay) {
        if (replay.tracks().size() != 1 || replay.pointCount() == 0)
            throw new ServiceException("此作业单尚无可修正的归档轨迹");
        if (replay.skippedInvalid() > 0)
            throw new ServiceException("归档存在无效定位点，请先处理源数据");
        return replay.tracks().get(0);
    }

    private void ensureTable() {
        if (!corrections.tableAvailable())
            throw new ServiceException("轨迹修正日志表尚未初始化", 503);
    }

    private void authenticate(Actor actor) {
        if (actor == null || actor.userId() <= 0) throw new ServiceException("请先登录", 401);
    }

    private Point validatePoint(PointInput point) {
        try { BoundaryCoordinates.validate(point.longitude(), point.latitude()); }
        catch (IllegalArgumentException invalid) { throw new ServiceException(invalid.getMessage()); }
        if (point.time() == null || point.time().isBlank() || point.time().length() > 40)
            throw new ServiceException("请按归档回放原样提交轨迹点时间");
        return new Point(point.longitude(), point.latitude(), point.time());
    }

    private String uuid(String requestId) {
        if (requestId != null && requestId.length() == 36) {
            try { return UUID.fromString(requestId).toString(); }
            catch (IllegalArgumentException ignored) { /* 返回统一校验错误 */ }
        }
        throw new ServiceException("requestId 必须为有效 UUID");
    }

    private String key(Point point) {
        String value = point.time() + "|" + Double.toHexString(point.longitude()) + "|" + Double.toHexString(point.latitude());
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}

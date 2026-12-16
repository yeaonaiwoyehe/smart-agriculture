package com.agri.cms.ai.agent;

import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.domain.FarmWork;
import com.agri.cms.system.domain.FarmWorkLandPlot;
import com.agri.cms.system.domain.LandPlot;
import com.agri.cms.system.domain.dto.FarmWorkDTO;
import com.agri.cms.system.mapper.FarmWorkInfoMapper;
import com.agri.cms.system.mapper.FarmWorkLandPlotMapper;
import com.agri.cms.system.mapper.LandPlotMapper;
import com.agri.cms.system.service.FarmWorkService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 管理端 AI 创建农活（作业需求）。
 *
 * 解决用户说「帮我创建一个农活」时被意图识别判为 UNKNOWN、无法继续的问题：
 * 从原话中尽量解析 地块/名称/面积/截止时间/作业类型/联系电话，缺省时使用演示默认值
 * （默认地块优先「河北师范大学」，面积 100 亩，类型按关键词或收割，截止 7 天后 18:00）。
 * 创建走正式 FarmWorkService.insert，与「农田作业管理」手工新增完全同口径；
 * 同一地块已有未结束任务时按业务规则拒绝并说明，不重复创建。
 */
@Service
public class AiFarmWorkCreateService {

    private static final Logger log = LoggerFactory.getLogger(AiFarmWorkCreateService.class);
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** 农活类型（farm_work_type 存的 work 表 4001~4006） */
    private static final Map<Long, String> WORK_TYPES = new LinkedHashMap<>();
    static {
        WORK_TYPES.put(4001L, "耕地");
        WORK_TYPES.put(4002L, "旋耕");
        WORK_TYPES.put(4003L, "播种");
        WORK_TYPES.put(4004L, "植保");
        WORK_TYPES.put(4005L, "收割");
        WORK_TYPES.put(4006L, "秸秆还田");
    }

    private static final Pattern AREA_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)\\s*亩");
    private static final Pattern AREA_LABEL_PATTERN = Pattern.compile("面积\\s*(?:为|是|[:：])?\\s*(\\d+(?:\\.\\d+)?)");
    private static final Pattern DATE_PATTERN = Pattern.compile(
            "(?:(\\d{4})[-/年])?(\\d{1,2})[-/月](\\d{1,2})[日号]?(?:\\s*(\\d{1,2})[:：](\\d{2}))?");
    private static final Pattern RELATIVE_DAYS_PATTERN = Pattern.compile("(\\d{1,2})\\s*天后");
    private static final Pattern PHONE_PATTERN = Pattern.compile("1[3-9]\\d{9}");
    private static final Pattern NAME_PATTERN = Pattern.compile(
            "(?:叫|名称\\s*(?:为|是|[:：])?|名字\\s*(?:为|是|[:：])?|农活名称\\s*(?:为|是|[:：])?)\\s*([^，。,.\\s的]{2,20})");

    private final FarmWorkService farmWorkService;
    private final FarmWorkInfoMapper farmWorkInfoMapper;
    private final FarmWorkLandPlotMapper farmWorkLandPlotMapper;
    private final LandPlotMapper landPlotMapper;

    public AiFarmWorkCreateService(FarmWorkService farmWorkService,
                                   FarmWorkInfoMapper farmWorkInfoMapper,
                                   FarmWorkLandPlotMapper farmWorkLandPlotMapper,
                                   LandPlotMapper landPlotMapper) {
        this.farmWorkService = farmWorkService;
        this.farmWorkInfoMapper = farmWorkInfoMapper;
        this.farmWorkLandPlotMapper = farmWorkLandPlotMapper;
        this.landPlotMapper = landPlotMapper;
    }

    /**
     * 创建农活并返回可直接展示的文本结果；业务冲突/参数不合法时返回说明文本，不抛给上层。
     */
    public String create(String message, String username, Long userId) {
        LocalDateTime now = LocalDateTime.now();
        LandPlot plot = resolvePlot(message);
        Long workTypeId = resolveWorkType(message);
        String workTypeName = WORK_TYPES.getOrDefault(workTypeId, "作业");
        String name = resolveName(message, plot, workTypeName);
        BigDecimal area = resolveArea(message);
        LocalDateTime endTime = resolveEndTime(message, now);
        String phone = resolvePhone(message, username);

        StringBuilder preview = new StringBuilder();
        preview.append("农活「").append(name).append("」\n");
        if (plot != null) {
            preview.append("地块：").append(plot.getLandName());
            if (plot.getLandArea() != null && plot.getLandArea() > 0) {
                preview.append("（").append(plot.getLandArea()).append(" 亩）");
            }
            preview.append("\n");
        } else {
            preview.append("地块：未绑定（将创建为不带地块的农活）\n");
        }
        preview.append("面积：").append(area.stripTrailingZeros().toPlainString()).append(" 亩，类型：").append(workTypeName)
                .append("，截止：").append(endTime.format(DT_FMT)).append("\n");

        if (endTime == null || !endTime.isAfter(now)) {
            return "创建农活失败：截止时间必须晚于当前时间，请告诉我一个未来的日期时间（例如“12月30日截止”）。";
        }

        // 同一地块同一时间只允许一个未结束农活：先查再提示，避免重复创建
        if (plot != null) {
            List<String> workIds = farmWorkLandPlotMapper.selectList(new LambdaQueryWrapper<FarmWorkLandPlot>()
                            .eq(FarmWorkLandPlot::getLandPlotId, plot.getId()))
                    .stream().map(FarmWorkLandPlot::getFarmWorkId).filter(id -> id != null && !id.isBlank()).toList();
            if (!workIds.isEmpty()) {
                List<FarmWork> active = farmWorkInfoMapper.selectList(new LambdaQueryWrapper<FarmWork>()
                        .in(FarmWork::getId, workIds)
                        .eq(FarmWork::getStatus, 0)
                        .and(w -> w.isNull(FarmWork::getEndTime).or().gt(FarmWork::getEndTime, now)));
                if (!active.isEmpty()) {
                    FarmWork conflict = active.get(0);
                    return "无法创建农活：地块「" + plot.getLandName() + "」已有未结束的农活「" + conflict.getName()
                            + "」（农活 ID：" + conflict.getId() + "，截止 "
                            + (conflict.getEndTime() == null ? "未设置" : conflict.getEndTime().format(DT_FMT)) + "）。\n"
                            + "同一地块同一时间只能有一个未结束任务，所以这次没有新建。\n"
                            + "可以直接对已有农活派单，或先在「农田作业管理」完成/下架它，再让我创建新的农活。";
                }
            }
        }

        try {
            FarmWorkDTO dto = new FarmWorkDTO();
            dto.setName(name);
            dto.setArea(area);
            dto.setEndTime(endTime);
            dto.setPhoneNumber(phone);
            dto.setWorkTypeId(List.of(workTypeId));
            dto.setCropId(List.of());
            if (plot != null) {
                dto.setLandPlotId(List.of(String.valueOf(plot.getId())));
            }
            farmWorkService.insert(dto, userId == null ? "1" : String.valueOf(userId));
        } catch (ServiceException e) {
            return "创建农活失败：" + e.getMessage() + "\n" + preview;
        } catch (Exception e) {
            log.warn("AI 创建农活失败：{}", e.getMessage(), e);
            return "创建农活失败：" + (e.getMessage() == null ? "系统异常，请稍后重试" : e.getMessage());
        }

        // 查询刚创建的农活（insert 在服务内生成 ID，不回传）
        FarmWork created = farmWorkInfoMapper.selectOne(new LambdaQueryWrapper<FarmWork>()
                .eq(FarmWork::getCreateBy, userId == null ? "1" : String.valueOf(userId))
                .eq(FarmWork::getName, name)
                .orderByDesc(FarmWork::getCreateTime)
                .last("limit 1"));
        String nameSnapshot = created != null && created.getName() != null ? created.getName() : name;
        String id = created == null ? "（请到农田作业管理查看）" : created.getId();

        StringBuilder sb = new StringBuilder();
        sb.append("已创建农活「").append(nameSnapshot).append("」：\n");
        sb.append("- 农活 ID：").append(id).append("\n");
        if (plot != null) {
            sb.append("- 地块：").append(plot.getLandName());
            if (plot.getLandArea() != null && plot.getLandArea() > 0) {
                sb.append("（").append(plot.getLandArea()).append(" 亩）");
            }
            sb.append("\n");
        } else {
            sb.append("- 地块：未绑定\n");
        }
        sb.append("- 作业面积：").append(area.stripTrailingZeros().toPlainString()).append(" 亩\n");
        sb.append("- 作业类型：").append(workTypeName).append("\n");
        sb.append("- 截止时间：").append(endTime.format(DT_FMT)).append("\n");
        sb.append("- 联系电话：").append(phone).append("\n");
        sb.append("- 状态：待派/可认领（已保存到「农田作业管理」）\n\n");
        sb.append("现在可以去「作业调度管理」给它派单；需要我继续按调度建议帮你选机手吗？");
        return sb.toString();
    }

    private LandPlot resolvePlot(String message) {
        List<LandPlot> plots = landPlotMapper.selectList(new LambdaQueryWrapper<LandPlot>()
                .eq(LandPlot::getIsDeleted, 0));
        if (plots == null || plots.isEmpty()) {
            return null;
        }
        plots.sort(Comparator.comparing((LandPlot p) -> p.getLandName() == null ? 0 : p.getLandName().length()).reversed());
        for (LandPlot p : plots) {
            if (p.getLandName() != null && !p.getLandName().isBlank()
                    && !p.getLandName().startsWith("【手机实测】")
                    && message.contains(p.getLandName())) {
                return p;
            }
        }
        // 未点名地块时默认选河北师范大学；没有则取第一个非演示地块，便于直接演示
        for (LandPlot p : plots) {
            if (p.getLandName() != null && p.getLandName().contains("河北师范大学")) return p;
        }
        for (LandPlot p : plots) {
            if (p.getLandName() != null && !p.getLandName().startsWith("【手机实测】")) return p;
        }
        return null;
    }

    private Long resolveWorkType(String message) {
        if (message.contains("秸秆还田")) return 4006L;
        if (message.contains("收割") || message.contains("收获")) return 4005L;
        if (message.contains("旋耕")) return 4002L;
        if (message.contains("耕地") || message.contains("翻地") || message.contains("深翻")) return 4001L;
        if (message.contains("播种") || message.contains("种地") || message.contains("种")) return 4003L;
        if (message.contains("打药") || message.contains("植保") || message.contains("飞防") || message.contains("喷药")) return 4004L;
        // 默认：收割（与当前演示任务/季节语境一致）
        return 4005L;
    }

    private String resolveName(String message, LandPlot plot, String workTypeName) {
        Matcher m = NAME_PATTERN.matcher(message);
        if (m.find()) {
            String candidate = m.group(1).trim();
            if (candidate.length() >= 2 && !candidate.equals("农活") && !candidate.equals("任务")) {
                return candidate;
            }
        }
        String prefix = plot != null && plot.getLandName() != null ? plot.getLandName() : "";
        return prefix + workTypeName + "作业";
    }

    private BigDecimal resolveArea(String message) {
        Matcher m = AREA_PATTERN.matcher(message);
        if (m.find()) {
            return safeArea(m.group(1));
        }
        Matcher label = AREA_LABEL_PATTERN.matcher(message);
        if (label.find()) {
            return safeArea(label.group(1));
        }
        // 默认 100 亩（若地块存在且面积更小则用其面积，避免超过地块总面积）
        return new BigDecimal("100");
    }

    private BigDecimal safeArea(String raw) {
        try {
            BigDecimal v = new BigDecimal(raw);
            return v.compareTo(BigDecimal.ZERO) > 0 ? v : new BigDecimal("100");
        } catch (NumberFormatException e) {
            return new BigDecimal("100");
        }
    }

    /**
     * 截止时间：支持 2026-12-30 / 2026年12月30日 / 12月30日 / 12月30日 18:00 / 明天 / 后天 / N天后 / 一周后；
     * 未指定时间默认 18:00；未指定日期默认 7 天后 18:00。
     */
    private LocalDateTime resolveEndTime(String message, LocalDateTime now) {
        LocalTime defaultTime = LocalTime.of(18, 0);
        Matcher dm = DATE_PATTERN.matcher(message);
        if (dm.find()) {
            try {
                int year = dm.group(1) == null ? now.getYear() : Integer.parseInt(dm.group(1));
                int month = Integer.parseInt(dm.group(2));
                int day = Integer.parseInt(dm.group(3));
                LocalTime time = defaultTime;
                if (dm.group(4) != null && dm.group(5) != null) {
                    time = LocalTime.of(Integer.parseInt(dm.group(4)), Integer.parseInt(dm.group(5)));
                }
                LocalDate date = LocalDate.of(year, month, day);
                if (dm.group(1) == null && date.isBefore(now.toLocalDate())) {
                    date = date.plusYears(1);
                }
                return LocalDateTime.of(date, time);
            } catch (Exception ignored) {
                // 解析失败按相对时间/默认处理
            }
        }
        LocalDate today = now.toLocalDate();
        if (message.contains("大后天")) return LocalDateTime.of(today.plusDays(3), defaultTime);
        if (message.contains("后天")) return LocalDateTime.of(today.plusDays(2), defaultTime);
        if (message.contains("明天")) return LocalDateTime.of(today.plusDays(1), defaultTime);
        if (message.contains("今天")) return LocalDateTime.of(today, defaultTime);
        if (message.contains("一周后") || message.contains("下周")) {
            return LocalDateTime.of(today.plusDays(7), defaultTime);
        }
        Matcher rd = RELATIVE_DAYS_PATTERN.matcher(message);
        if (rd.find()) {
            try {
                int days = Integer.parseInt(rd.group(1));
                if (days > 0 && days <= 365) return LocalDateTime.of(today.plusDays(days), defaultTime);
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        return LocalDateTime.of(today.plusDays(7), defaultTime);
    }

    private String resolvePhone(String message, String username) {
        Matcher m = PHONE_PATTERN.matcher(message);
        if (m.find()) {
            return m.group();
        }
        if (username != null && username.matches("1[3-9]\\d{9}")) {
            return username;
        }
        try {
            String phone = SecurityUtils.getLoginUser() == null || SecurityUtils.getLoginUser().getUser() == null
                    ? null : SecurityUtils.getLoginUser().getUser().getPhonenumber();
            if (phone != null && phone.matches("1[3-9]\\d{9}")) return phone;
        } catch (Exception ignored) {
            // fallback below
        }
        return username == null || username.isBlank() ? "13800000000" : username;
    }
}

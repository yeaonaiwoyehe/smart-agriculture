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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 管理端 AI 创建农活（作业需求）——逐项追问、确认后创建。
 *
 * 不再使用默认参数直接创建：用户说「帮我创建一个农活」后，按
 * 名称 → 地块 → 作业类型 → 面积 → 截止时间 → 联系电话 的顺序逐项询问；
 * 如果用户一开始就带了部分信息（如「叫玉米播种，200亩，旋耕」），先记下，
 * 只追问缺的项；全部问完后展示汇总并等待「确认创建」才真正写入。
 *
 * 草稿状态保存在内存中，按 conversationId 隔离（30 分钟过期）；写入走正式
 * FarmWorkService.insert，与「农田作业管理」手工新增同口径。
 */
@Service
public class AiFarmWorkCreateService {

    private static final Logger log = LoggerFactory.getLogger(AiFarmWorkCreateService.class);
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final long DRAFT_TTL_MS = 30L * 60 * 1000;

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
    private static final Pattern AREA_NUMBER_PATTERN = Pattern.compile("(\\d+(?:\\.\\d+)?)");
    private static final Pattern DATE_PATTERN = Pattern.compile(
            "(?:(\\d{4})[-/年])?(\\d{1,2})[-/月](\\d{1,2})[日号]?(?:\\s*(\\d{1,2})[:：](\\d{2}))?");
    private static final Pattern RELATIVE_DAYS_PATTERN = Pattern.compile("(\\d{1,2})\\s*天后");
    private static final Pattern PHONE_PATTERN = Pattern.compile("1[3-9]\\d{9}");
    private static final Pattern NAME_PATTERN = Pattern.compile(
            "(?:叫|名称\\s*(?:为|是|[:：])?|名字\\s*(?:为|是|[:：])?|农活名称\\s*(?:为|是|[:：])?)\\s*([^，。,.\\s的]{2,20})");
    private static final Pattern WORK_TYPE_ID_PATTERN = Pattern.compile("400[1-6]");

    /** 编辑提示：用户在创建农活过程中说「改面积 80」「把地块换成…」等 */
    private static final Pattern EDIT_CUE = Pattern.compile(
            "(改|修改|更正|更新|换|调成|调整为|写成|写错|错了|不对|应为|应该是|把|将)");
    private static final String EDIT_PREFIX = "^(?:请|帮我)?(?:修改|改|更正|更新|换|调整|把|将)?(?:一下)?\\s*";
    private static final Pattern EDIT_AREA = Pattern.compile(
            EDIT_PREFIX + "(?:作业面积|面积|亩数)[^\\d]{0,12}(\\d+(?:\\.\\d+)?)");
    private static final Pattern EDIT_PHONE = Pattern.compile(
            EDIT_PREFIX + "(?:联系电话|电话号码|电话|手机号|手机).*?(1[3-9]\\d{9}|用当前账号)");
    private static final Pattern EDIT_DEADLINE = Pattern.compile(
            EDIT_PREFIX + "(?:截止时间|截止日期|截止|时间)\\s*(?:改为|改成|换成|调整为|为|是|:|：)?\\s*(.+)$");
    private static final Pattern EDIT_TYPE = Pattern.compile(
            EDIT_PREFIX + "(?:作业类型|类型)\\s*(?:改为|改成|换成|调整为|为|是|:|：)?\\s*(耕地|旋耕|播种|植保|收割|秸秆还田|400[1-6])");
    private static final Pattern EDIT_PLOT = Pattern.compile(
            EDIT_PREFIX + "(?:地块|土地)\\s*(?:改为|改成|换成|调整为|为|是|:|：)?\\s*(.+)$");
    private static final Pattern EDIT_NAME = Pattern.compile(
            EDIT_PREFIX + "(?:农活名称|名称|名字)\\s*(?:改为|改成|换成|调整为|为|是|:|：)?\\s*(.+)$");

    private final FarmWorkService farmWorkService;
    private final FarmWorkInfoMapper farmWorkInfoMapper;
    private final FarmWorkLandPlotMapper farmWorkLandPlotMapper;
    private final LandPlotMapper landPlotMapper;

    /** conversationId → 创建农活草稿 */
    private final Map<Long, Draft> drafts = new ConcurrentHashMap<>();

    public AiFarmWorkCreateService(FarmWorkService farmWorkService,
                                   FarmWorkInfoMapper farmWorkInfoMapper,
                                   FarmWorkLandPlotMapper farmWorkLandPlotMapper,
                                   LandPlotMapper landPlotMapper) {
        this.farmWorkService = farmWorkService;
        this.farmWorkInfoMapper = farmWorkInfoMapper;
        this.farmWorkLandPlotMapper = farmWorkLandPlotMapper;
        this.landPlotMapper = landPlotMapper;
    }

    /** 当前会话是否有待回答的创建农活草稿（过期自动清理）。 */
    public boolean hasPending(Long conversationId) {
        if (conversationId == null) return false;
        Draft d = drafts.get(conversationId);
        if (d == null) return false;
        if (expired(d)) {
            drafts.remove(conversationId);
            return false;
        }
        return true;
    }

    /** 取消当前会话的创建草稿；没有草稿返回 null。 */
    public String cancel(Long conversationId) {
        if (conversationId == null) return null;
        Draft removed = drafts.remove(conversationId);
        return removed == null ? null : "好的，已取消创建农活，没有写入任何数据。";
    }

    /**
     * 开始创建：解析首句里已明确给出的字段（不设默认值），保存草稿并追问第一个缺失项。
     */
    public String start(Long conversationId, String message, String username, Long userId) {
        Draft d = new Draft();
        d.conversationId = conversationId;
        d.username = username;
        d.userId = userId;
        d.updatedAt = System.currentTimeMillis();
        parseInitial(message == null ? "" : message, d, username);
        drafts.put(conversationId, d);

        List<String> known = new ArrayList<>();
        if (d.name != null) known.add("名称「" + d.name + "」");
        if (d.plotAnswered) known.add("地块「" + (d.plotName == null ? "不绑定" : d.plotName) + "」");
        if (d.workTypeId != null) known.add("类型「" + d.workTypeName + "」");
        if (d.area != null) known.add("面积 " + areaText(d.area) + " 亩");
        if (d.deadline != null) known.add("截止时间 " + d.deadline.format(DT_FMT));
        if (d.phone != null) known.add("电话 " + d.phone);
        String prefix = known.isEmpty() ? "可以啊，" : "可以啊，已记下" + String.join("、", known) + "。";
        return promptNext(d, prefix);
    }

    /**
     * 处理用户对当前追问的回答（或对汇总的确认/取消）。
     */
    public String answer(Long conversationId, String message, String username, Long userId) {
        Draft d = conversationId == null ? null : drafts.get(conversationId);
        if (d == null) {
            return "当前没有正在创建的农活；如果要创建，请说「帮我创建一个农活」。";
        }
        if (expired(d)) {
            drafts.remove(conversationId);
            return "上次创建农活的会话已超时（30 分钟），请重新说「帮我创建一个农活」。";
        }
        String msg = message == null ? "" : message.trim();
        if (isCancel(msg)) {
            drafts.remove(conversationId);
            return "好的，已取消创建农活，没有写入任何数据。";
        }
        d.updatedAt = System.currentTimeMillis();
        d.username = username;
        d.userId = userId;

        if ("confirm".equals(d.field)) {
            if (isConfirm(msg)) {
                return createFromDraft(d);
            }
            String edited = tryApplyEdits(d, msg, username);
            if (edited != null) {
                return edited;
            }
            if (EDIT_CUE.matcher(msg).find() || msg.contains("修改")) {
                return editHelp(d);
            }
            return "请回复「确认创建」我就写入；回复「取消」放弃本次创建。\n" + editExamples();
        }

        // 任意步骤都允许修改之前填过的字段，例如正在问电话时说「改面积 80」
        if (EDIT_CUE.matcher(msg).find()) {
            String edited = tryApplyEdits(d, msg, username);
            if (edited != null) {
                return edited;
            }
        }

        String label = "";
        switch (d.field == null ? "" : d.field) {
            case "name": {
                String name = cleanName(msg);
                if (name == null) {
                    return "农活名称需要 2~30 个字，请重新告诉我名字（例如：小麦收割）。";
                }
                d.name = name;
                label = "名称「" + name + "」";
                break;
            }
            case "plot": {
                if (isNoPlot(msg)) {
                    d.plotId = null;
                    d.plotName = null;
                    d.plotAnswered = true;
                    label = "地块「不绑定」";
                    break;
                }
                LandPlot plot = matchPlot(msg);
                if (plot == null) {
                    return "没有找到地块「" + msg + "」。请从下面选择：\n" + plotListText()
                            + "\n不绑定地块请回复「不绑定」。";
                }
                d.plotId = plot.getId();
                d.plotName = plot.getLandName();
                d.plotAnswered = true;
                label = "地块「" + plot.getLandName() + "」";
                break;
            }
            case "workType": {
                Long wt = parseWorkType(msg);
                if (wt == null) {
                    return "没有识别到作业类型，请回复：耕地、旋耕、播种、植保、收割、秸秆还田（或 4001~4006）。";
                }
                d.workTypeId = wt;
                d.workTypeName = WORK_TYPES.get(wt);
                label = "类型「" + d.workTypeName + "」";
                break;
            }
            case "area": {
                BigDecimal area = parseAreaAnswer(msg);
                if (area == null) {
                    return "面积请回复一个大于 0 的数字（单位亩，例如 100）。";
                }
                d.area = area;
                label = "面积 " + areaText(area) + " 亩";
                break;
            }
            case "deadline": {
                LocalDateTime end = parseEndTime(msg);
                LocalDateTime now = LocalDateTime.now();
                if (end == null || !end.isAfter(now)) {
                    return "截止时间没识别到或已经过期，请按「12月30日 18:00」「2026-12-30 18:00」或「明天 18:00」的格式告诉我。";
                }
                d.deadline = end;
                label = "截止时间 " + end.format(DT_FMT);
                break;
            }
            case "phone": {
                String phone = parsePhoneAnswer(msg, username);
                if (phone == null) {
                    return "联系电话需要 11 位手机号，或回复「用当前账号」。";
                }
                d.phone = phone;
                label = "电话 " + phone;
                break;
            }
            default:
                return "请继续说「帮我创建一个农活」重新开始。";
        }
        return promptNext(d, "好的，" + label + "已记下。");
    }

    /** 按固定顺序找下一个缺失项并追问；全部齐了展示汇总等待确认。 */
    private String promptNext(Draft d, String prefix) {
        if (d.name == null) {
            d.field = "name";
            return prefix + "你要创建的农活叫什么名字？（例如：小麦收割）";
        }
        if (!d.plotAnswered) {
            d.field = "plot";
            return prefix + "要在哪块地上创建？请回复地块名称，可选：\n" + plotListText()
                    + "\n不绑定地块请回复「不绑定」。";
        }
        if (d.workTypeId == null) {
            d.field = "workType";
            return prefix + "作业类型是什么？可回复：耕地、旋耕、播种、植保、收割、秸秆还田（或 4001~4006）。";
        }
        if (d.area == null) {
            d.field = "area";
            return prefix + "作业面积是多少亩？（只回复数字即可，例如 100）";
        }
        if (d.deadline == null) {
            d.field = "deadline";
            return prefix + "截止时间是什么时候？请给出日期和时间，例如：12月30日 18:00、2026-12-30 18:00、明天 18:00、3天后。";
        }
        if (d.phone == null) {
            d.field = "phone";
            return prefix + "联系电话是多少？请回复 11 位手机号；使用当前账号手机号请回复「用当前账号」。";
        }
        d.field = "confirm";
        return prefix + "请确认创建以下农活：\n"
                + "- 名称：" + d.name + "\n"
                + "- 地块：" + (d.plotId == null ? "不绑定" : d.plotName) + "\n"
                + "- 作业类型：" + d.workTypeName + "\n"
                + "- 作业面积：" + areaText(d.area) + " 亩\n"
                + "- 截止时间：" + d.deadline.format(DT_FMT) + "\n"
                + "- 联系电话：" + d.phone + "\n"
                + "回复「确认创建」我就创建；回复「取消」放弃。\n"
                + editExamples();
    }

    /** 修改提示：在确认汇总时告诉用户可以直接改哪一项。 */
    private static String editExamples() {
        return "要修改哪一项可以直接回复，例如：「改面积 80」「改地块 河北师范大学」「改类型 收割」"
                + "「改截止时间 2027-01-05 18:00」「改联系电话 17632087155」「改名称 小麦收割」。";
    }

    /** 返回当前草稿和可用的修改命令，供用户核对后修改。 */
    private String editHelp(Draft d) {
        StringBuilder sb = new StringBuilder("当前草稿：\n");
        sb.append("- 名称：").append(d.name == null ? "未填" : d.name).append("\n");
        sb.append("- 地块：").append(!d.plotAnswered ? "未填" : (d.plotId == null ? "不绑定" : d.plotName)).append("\n");
        sb.append("- 作业类型：").append(d.workTypeId == null ? "未填" : d.workTypeName).append("\n");
        sb.append("- 作业面积：").append(d.area == null ? "未填" : areaText(d.area) + " 亩").append("\n");
        sb.append("- 截止时间：").append(d.deadline == null ? "未填" : d.deadline.format(DT_FMT)).append("\n");
        sb.append("- 联系电话：").append(d.phone == null ? "未填" : d.phone).append("\n");
        sb.append(editExamples()).append("\n全部无误后回复「确认创建」，放弃回复「取消」。");
        return sb.toString();
    }

    /**
     * 尝试按「改字段 值」的方式更新草稿；返回更新后的提示，未匹配任何字段返回 null。
     * 所有修改只改内存草稿，用户再次回复「确认创建」前不会写入数据库。
     */
    private String tryApplyEdits(Draft d, String msg, String username) {
        if (msg == null || msg.isBlank()) return null;
        String m = msg.trim();
        String label = null;
        Matcher nameMatcher = EDIT_NAME.matcher(m);
        if (nameMatcher.find()) {
            String name = cleanName(nameMatcher.group(1));
            if (name == null) {
                return "农活名称需要 2~30 个字，请重新回复，例如「改名称 小麦收割」。";
            }
            d.name = name;
            label = "名称「" + name + "」";
        }
        if (label == null) {
            Matcher areaMatcher = EDIT_AREA.matcher(m);
            if (areaMatcher.find()) {
                BigDecimal area = positive(areaMatcher.group(1));
                if (area == null) return "面积请回复一个大于 0 的数字，例如「改面积 80」。";
                d.area = area;
                label = "面积 " + areaText(area) + " 亩";
            }
        }
        if (label == null) {
            Matcher plotMatcher = EDIT_PLOT.matcher(m);
            if (plotMatcher.find()) {
                String value = plotMatcher.group(1).trim();
                if (value.contains("不绑定") || value.contains("无地块")) {
                    d.plotId = null;
                    d.plotName = null;
                    d.plotAnswered = true;
                    label = "地块「不绑定」";
                } else {
                    LandPlot plot = matchPlot(value);
                    if (plot == null) {
                        return "没有找到地块「" + value + "」。请从下面选择：\n" + plotListText()
                                + "\n要改成不绑定请回复「改地块 不绑定」。";
                    }
                    d.plotId = plot.getId();
                    d.plotName = plot.getLandName();
                    d.plotAnswered = true;
                    label = "地块「" + plot.getLandName() + "」";
                }
            }
        }
        if (label == null) {
            Matcher typeMatcher = EDIT_TYPE.matcher(m);
            if (typeMatcher.find()) {
                Long wt = parseWorkType(typeMatcher.group(1));
                if (wt == null) {
                    return "没有识别到作业类型，请回复：耕地、旋耕、播种、植保、收割、秸秆还田（例如「改类型 收割」）。";
                }
                d.workTypeId = wt;
                d.workTypeName = WORK_TYPES.get(wt);
                label = "类型「" + d.workTypeName + "」";
            }
        }
        if (label == null) {
            Matcher deadlineMatcher = EDIT_DEADLINE.matcher(m);
            if (deadlineMatcher.find()) {
                LocalDateTime end = parseEndTime(deadlineMatcher.group(1));
                if (end == null || !end.isAfter(LocalDateTime.now())) {
                    return "截止时间没识别到或已经过期，请按「改截止时间 2027-01-05 18:00」的格式告诉我。";
                }
                d.deadline = end;
                label = "截止时间 " + end.format(DT_FMT);
            }
        }
        if (label == null) {
            Matcher phoneMatcher = EDIT_PHONE.matcher(m);
            if (phoneMatcher.find()) {
                String phone = parsePhoneAnswer(phoneMatcher.group(1), username);
                if (phone == null) {
                    return "联系电话需要 11 位手机号，或回复「改联系电话 用当前账号」。";
                }
                d.phone = phone;
                label = "电话 " + phone;
            }
        }
        if (label == null) {
            return null;
        }
        return promptNext(d, "已更新" + label + "。");
    }

    /** 草稿齐全并确认后，走正式 FarmWorkService 创建。 */
    private String createFromDraft(Draft d) {
        LocalDateTime now = LocalDateTime.now();
        if (d.deadline == null || !d.deadline.isAfter(now)) {
            d.deadline = null;
            d.field = "deadline";
            return "截止时间已经过了，请重新告诉我一个未来的截止时间（例如：12月30日 18:00）。";
        }
        if (d.name == null || d.workTypeId == null || d.area == null || d.phone == null) {
            return promptNext(d, "还有信息没填完：");
        }
        if (d.plotId != null) {
            List<String> workIds = farmWorkLandPlotMapper.selectList(new LambdaQueryWrapper<FarmWorkLandPlot>()
                            .eq(FarmWorkLandPlot::getLandPlotId, d.plotId))
                    .stream().map(FarmWorkLandPlot::getFarmWorkId)
                    .filter(id -> id != null && !id.isBlank()).toList();
            if (!workIds.isEmpty()) {
                List<FarmWork> active = farmWorkInfoMapper.selectList(new LambdaQueryWrapper<FarmWork>()
                        .in(FarmWork::getId, workIds)
                        .eq(FarmWork::getStatus, 0)
                        .and(w -> w.isNull(FarmWork::getEndTime).or().gt(FarmWork::getEndTime, now)));
                if (!active.isEmpty()) {
                    FarmWork conflict = active.get(0);
                    drafts.remove(d.conversationId);
                    return "无法创建农活：地块「" + d.plotName + "」已有未结束的农活「" + conflict.getName()
                            + "」（农活 ID：" + conflict.getId() + "，截止 "
                            + (conflict.getEndTime() == null ? "未设置" : conflict.getEndTime().format(DT_FMT)) + "）。\n"
                            + "同一地块同一时间只能有一个未结束任务，本次创建已结束，没有写入数据。\n"
                            + "可以直接对已有农活派单，或先在「农田作业管理」完成/下架它，再让我创建新的农活。";
                }
            }
        }
        try {
            FarmWorkDTO dto = new FarmWorkDTO();
            dto.setName(d.name);
            dto.setArea(d.area);
            dto.setEndTime(d.deadline);
            dto.setPhoneNumber(d.phone);
            dto.setWorkTypeId(List.of(d.workTypeId));
            dto.setCropId(List.of());
            if (d.plotId != null) {
                dto.setLandPlotId(List.of(String.valueOf(d.plotId)));
            }
            farmWorkService.insert(dto, d.userId == null ? "1" : String.valueOf(d.userId));
        } catch (ServiceException e) {
            drafts.remove(d.conversationId);
            return "创建农活失败：" + e.getMessage();
        } catch (Exception e) {
            log.warn("AI 创建农活失败：{}", e.getMessage(), e);
            drafts.remove(d.conversationId);
            return "创建农活失败：" + (e.getMessage() == null ? "系统异常，请稍后重试" : e.getMessage());
        }
        FarmWork created = farmWorkInfoMapper.selectOne(new LambdaQueryWrapper<FarmWork>()
                .eq(FarmWork::getCreateBy, d.userId == null ? "1" : String.valueOf(d.userId))
                .eq(FarmWork::getName, d.name)
                .orderByDesc(FarmWork::getCreateTime)
                .last("limit 1"));
        drafts.remove(d.conversationId);

        StringBuilder sb = new StringBuilder();
        sb.append("已创建农活「").append(d.name).append("」：\n");
        sb.append("- 农活 ID：").append(created == null ? "（请到农田作业管理查看）" : created.getId()).append("\n");
        sb.append("- 地块：").append(d.plotId == null ? "未绑定" : d.plotName).append("\n");
        sb.append("- 作业类型：").append(d.workTypeName).append("\n");
        sb.append("- 作业面积：").append(areaText(d.area)).append(" 亩\n");
        sb.append("- 截止时间：").append(d.deadline.format(DT_FMT)).append("\n");
        sb.append("- 联系电话：").append(d.phone).append("\n");
        sb.append("- 状态：待派/可认领（已保存到「农田作业管理」）\n\n");
        sb.append("现在可以直接说「继续派单」，我会按调度建议选好机手和农机，确认后写入；也可以到「作业调度管理」手工派单。");
        return sb.toString();
    }

    /* ---------------- 首句解析（只记明确给出的，不给默认值） ---------------- */

    private void parseInitial(String message, Draft d, String username) {
        if (message.isBlank()) return;
        Matcher nm = NAME_PATTERN.matcher(message);
        if (nm.find()) {
            String candidate = cleanName(nm.group(1));
            if (candidate != null) d.name = candidate;
        }
        LandPlot plot = matchPlot(message);
        if (plot != null) {
            d.plotId = plot.getId();
            d.plotName = plot.getLandName();
            d.plotAnswered = true;
        } else if (isNoPlot(message)) {
            d.plotAnswered = true;
        }
        Long wt = parseWorkType(message);
        if (wt != null) {
            d.workTypeId = wt;
            d.workTypeName = WORK_TYPES.get(wt);
        }
        BigDecimal area = parseAreaInitial(message);
        if (area != null) d.area = area;
        LocalDateTime end = parseEndTime(message);
        if (end != null && end.isAfter(LocalDateTime.now())) d.deadline = end;
        String phone = parsePhoneInitial(message, username);
        if (phone != null) d.phone = phone;
    }

    private String cleanName(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        s = s.replaceAll("^(名字叫|名字是|名称叫|名称是|名字|名称|叫|是)[:：]?\\s*", "");
        s = s.replaceAll("[\\s，。,.!！?？]+$", "");
        if (s.length() < 2 || s.length() > 30) return null;
        if (s.equals("农活") || s.equals("任务") || s.equals("一个农活")) return null;
        return s;
    }

    private BigDecimal parseAreaInitial(String message) {
        Matcher m = AREA_PATTERN.matcher(message);
        if (m.find()) return positive(m.group(1));
        return null;
    }

    private BigDecimal parseAreaAnswer(String reply) {
        BigDecimal area = parseAreaInitial(reply);
        if (area != null) return area;
        Matcher m = AREA_NUMBER_PATTERN.matcher(reply);
        if (m.find()) return positive(m.group(1));
        return null;
    }

    private BigDecimal positive(String raw) {
        try {
            BigDecimal v = new BigDecimal(raw);
            return v.compareTo(BigDecimal.ZERO) > 0 ? v : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 首句里明确出现的作业类型（含 4001~4006 或关键词）；没出现返回 null。 */
    private Long parseWorkType(String message) {
        Matcher idm = WORK_TYPE_ID_PATTERN.matcher(message);
        if (idm.find()) {
            try {
                long id = Long.parseLong(idm.group());
                if (WORK_TYPES.containsKey(id)) return id;
            } catch (NumberFormatException ignored) {
                // continue keywords
            }
        }
        if (message.contains("秸秆还田")) return 4006L;
        if (message.contains("收割") || message.contains("收获")) return 4005L;
        if (message.contains("旋耕")) return 4002L;
        if (message.contains("耕地") || message.contains("翻地") || message.contains("深翻")) return 4001L;
        if (message.contains("播种") || message.contains("种地")) return 4003L;
        if (message.contains("打药") || message.contains("植保") || message.contains("飞防") || message.contains("喷药")) return 4004L;
        // 单独的“种”放在最后，避免误伤“播种/种地”
        if (message.contains("种")) return 4003L;
        return null;
    }

    /** 匹配原话里出现的已有地块（取名称最长匹配）；没匹配返回 null。 */
    private LandPlot matchPlot(String message) {
        if (message == null || message.isBlank()) return null;
        List<LandPlot> plots = activePlots();
        for (LandPlot p : plots) {
            if (p.getLandName() != null && !p.getLandName().isBlank() && message.contains(p.getLandName())) {
                return p;
            }
        }
        return null;
    }

    private boolean isNoPlot(String message) {
        if (message == null) return false;
        return message.contains("不绑定") || message.contains("不绑地块") || message.contains("不选地块")
                || message.contains("不用地块") || message.equals("无") || message.equals("跳过");
    }

    private List<LandPlot> activePlots() {
        List<LandPlot> plots = landPlotMapper.selectList(new LambdaQueryWrapper<LandPlot>()
                .eq(LandPlot::getIsDeleted, 0));
        if (plots == null) return List.of();
        List<LandPlot> usable = new ArrayList<>();
        for (LandPlot p : plots) {
            if (p.getLandName() != null && !p.getLandName().isBlank()
                    && !p.getLandName().startsWith("【手机实测】")) {
                usable.add(p);
            }
        }
        usable.sort(Comparator.comparing((LandPlot p) -> p.getLandName().length()).reversed());
        return usable;
    }

    private String plotListText() {
        List<LandPlot> plots = activePlots();
        if (plots.isEmpty()) return "（当前没有可用地块，可回复「不绑定」）";
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (LandPlot p : plots) {
            if (shown++ >= 8) break;
            sb.append("- ").append(p.getLandName());
            if (p.getLandArea() != null && p.getLandArea() > 0) {
                sb.append("（").append(p.getLandArea()).append(" 亩）");
            }
            sb.append("\n");
        }
        if (plots.size() > 8) sb.append("…等共 ").append(plots.size()).append(" 块\n");
        return sb.toString().trim();
    }

    /**
     * 解析明确给出的截止时间（日期/相对时间）；未给出返回 null，不设默认值。
     * 支持 2026-12-30 18:00、12月30日 18:00、明天 18:00、3天后、一周后；只给日期默认当天 18:00。
     */
    private LocalDateTime parseEndTime(String message) {
        if (message == null || message.isBlank()) return null;
        LocalTime defaultTime = LocalTime.of(18, 0);
        Matcher dm = DATE_PATTERN.matcher(message);
        if (dm.find()) {
            try {
                int year = dm.group(1) == null ? LocalDate.now().getYear() : Integer.parseInt(dm.group(1));
                int month = Integer.parseInt(dm.group(2));
                int day = Integer.parseInt(dm.group(3));
                LocalTime time = defaultTime;
                if (dm.group(4) != null && dm.group(5) != null) {
                    time = LocalTime.of(Integer.parseInt(dm.group(4)), Integer.parseInt(dm.group(5)));
                }
                LocalDate date = LocalDate.of(year, month, day);
                if (dm.group(1) == null && date.isBefore(LocalDate.now())) {
                    date = date.plusYears(1);
                }
                return LocalDateTime.of(date, time);
            } catch (Exception ignored) {
                return null;
            }
        }
        LocalDate today = LocalDate.now();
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
                return null;
            }
        }
        return null;
    }

    private String parsePhoneInitial(String message, String username) {
        if (message == null) return null;
        Matcher m = PHONE_PATTERN.matcher(message);
        if (m.find()) return m.group();
        if (message.contains("用当前账号") || message.contains("当前账号") || message.contains("用我的")
                || message.contains("本人手机")) {
            return currentAccountPhone(username);
        }
        return null;
    }

    private String parsePhoneAnswer(String reply, String username) {
        if (reply == null) return null;
        if (reply.contains("取消")) return null;
        String p = parsePhoneInitial(reply, username);
        if (p != null) return p;
        // 纯数字手机号必须 11 位
        String digits = reply.replaceAll("\\D", "");
        return digits.length() == 11 && digits.matches("1[3-9]\\d{9}") ? digits : null;
    }

    private String currentAccountPhone(String username) {
        if (username != null && username.matches("1[3-9]\\d{9}")) return username;
        try {
            String phone = SecurityUtils.getLoginUser() == null || SecurityUtils.getLoginUser().getUser() == null
                    ? null : SecurityUtils.getLoginUser().getUser().getPhonenumber();
            if (phone != null && phone.matches("1[3-9]\\d{9}")) return phone;
        } catch (Exception ignored) {
            // fallback
        }
        return username == null || username.isBlank() ? null : username;
    }

    private boolean isCancel(String message) {
        if (message == null || message.isBlank()) return false;
        String m = message.trim();
        return m.contains("取消") || m.startsWith("算了") || m.startsWith("不创建") || m.startsWith("不建了")
                || m.startsWith("不用了") || m.startsWith("放弃") || m.startsWith("先不建") || m.equals("不");
    }

    private boolean isConfirm(String message) {
        if (message == null || message.isBlank()) return false;
        String m = message.trim();
        if (m.contains("不确认") || m.contains("别创建") || m.contains("先别")
                || m.startsWith("不对") || m.contains("修改") || m.contains("改成")) {
            return false;
        }
        if (m.matches("^(确认创建|确认|确定|创建吧|创建|可以|好的|好|没问题|是的|OK|ok|行|对)$")) {
            return true;
        }
        return m.contains("确认创建") || m.contains("确定创建") || m.contains("可以创建") || m.contains("创建吧");
    }

    private boolean expired(Draft d) {
        return System.currentTimeMillis() - d.updatedAt > DRAFT_TTL_MS;
    }

    private String areaText(BigDecimal area) {
        return area == null ? "" : area.stripTrailingZeros().toPlainString();
    }

    private static final class Draft {
        Long conversationId;
        String username;
        Long userId;
        String name;
        Long plotId;
        String plotName;
        boolean plotAnswered;
        Long workTypeId;
        String workTypeName;
        BigDecimal area;
        LocalDateTime deadline;
        String phone;
        String field;
        long updatedAt;
    }
}

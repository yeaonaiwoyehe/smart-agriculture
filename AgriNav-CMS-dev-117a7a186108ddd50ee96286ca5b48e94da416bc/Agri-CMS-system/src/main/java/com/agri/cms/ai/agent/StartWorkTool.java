package com.agri.cms.ai.agent;

import com.agri.cms.ai.tool.AgentTool;
import com.agri.cms.ai.tool.ToolResult;
import com.agri.cms.common.utils.SecurityUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 开始作业工具（A-12，写工具）。
 *
 * 农机手在指定地块、按指定作业类型开始作业，可携带幅宽与开始定位；
 * 写操作需二次确认，开始点超界时给出提醒。
 *
 * @author agrinav
 */
@Component
public class StartWorkTool implements AgentTool {

    private static final String PLOT_ID = "plot_id";
    private static final String WORK_NO = "work_no";
    private static final String WORK_TYPE = "work_type";
    private static final String WIDTH = "width";
    private static final String REPORTED_AREA = "reported_area";
    private static final String LONGITUDE = "longitude";
    private static final String LATITUDE = "latitude";

    /** 默认作业幅宽（厘米） */
    private static final int DEFAULT_WIDTH = 200;

    private final ObjectMapper objectMapper;
    private final WorkOrderService workOrderService;

    public StartWorkTool(ObjectMapper objectMapper, WorkOrderService workOrderService) {
        this.objectMapper = objectMapper;
        this.workOrderService = workOrderService;
    }

    @Override
    public String name() {
        return "start_work";
    }

    @Override
    public String description() {
        return "开始一项作业并生成作业单号。需要作业类型 work_type（4001-4006），地块可通过 plot_id（数字地块编号）或 work_no（农活/工单编号，如 F005）二选一提供，可选幅宽 width（厘米，未提供时默认 200 厘米）、农户/终端上报面积 reported_area（亩，用于和 GPS 实际面积核算差异率）与当前定位经纬度。当用户说开始作业、开始干活、下地干活时调用。";
    }

    @Override
    public List<String> requiredParams() {
        // plot_id 可由 work_no 解析，因此不放入必填，执行时再校验二选一
        return List.of(WORK_TYPE);
    }

    @Override
    public JsonNode parametersSchema() {
        ObjectNode schema = objectMapper.createObjectNode();
        schema.put("type", "object");

        ObjectNode properties = objectMapper.createObjectNode();

        ObjectNode plotId = objectMapper.createObjectNode();
        plotId.put("type", "integer");
        plotId.put("description", "地块编号（数字，与 work_no 二选一）");
        properties.set(PLOT_ID, plotId);

        ObjectNode workNo = objectMapper.createObjectNode();
        workNo.put("type", "string");
        workNo.put("description", "农活/工单编号，如 F005（与 plot_id 二选一，提供后会自动解析对应地块）");
        properties.set(WORK_NO, workNo);

        ObjectNode workType = objectMapper.createObjectNode();
        workType.put("type", "integer");
        workType.put("description", "作业类型编号（4001 耕地、4002 旋耕、4003 播种、4004 植保、4005 收割、4006 秸秆还田）");
        properties.set(WORK_TYPE, workType);

        ObjectNode width = objectMapper.createObjectNode();
        width.put("type", "integer");
        width.put("description", "作业幅宽（厘米，可选；用户未提供时默认 200 厘米）");
        properties.set(WIDTH, width);

        ObjectNode reportedArea = objectMapper.createObjectNode();
        reportedArea.put("type", "number");
        reportedArea.put("description", "农户/终端上报的作业面积（亩，可选，用于和 GPS 实际面积核算差异率）");
        properties.set(REPORTED_AREA, reportedArea);

        ObjectNode longitude = objectMapper.createObjectNode();
        longitude.put("type", "number");
        longitude.put("description", "当前定位经度（可选，用于超界判断）");
        properties.set(LONGITUDE, longitude);

        ObjectNode latitude = objectMapper.createObjectNode();
        latitude.put("type", "number");
        latitude.put("description", "当前定位纬度（可选，用于超界判断）");
        properties.set(LATITUDE, latitude);

        schema.set("properties", properties);

        ArrayNode required = objectMapper.createArrayNode();
        required.add(WORK_TYPE);
        schema.set("required", required);
        return schema;
    }

    @Override
    public boolean isWriteOperation() {
        return true;
    }

    /**
     * 面向农机手的确认文案，不出现工具名与参数名；幅宽始终展示（默认 200 厘米）。
     */
    @Override
    public String buildSummary(Map<String, Object> arguments) {
        Long plotId = ToolArgs.toLong(ToolArgs.get(arguments, PLOT_ID));
        String workNo = ToolArgs.toText(ToolArgs.get(arguments, WORK_NO));
        Long workType = ToolArgs.toLong(ToolArgs.get(arguments, WORK_TYPE));
        Integer width = ToolArgs.toInt(ToolArgs.get(arguments, WIDTH));
        if (width == null || width <= 0) {
            width = DEFAULT_WIDTH;
        }

        if (plotId == null && workNo != null && !workNo.isBlank()) {
            plotId = workOrderService.resolvePlotIdByWorkNo(workNo);
        }
        String plotName = plotId == null ? null : workOrderService.plotName(plotId);
        if (plotName == null && workNo != null && !workNo.isBlank()) {
            plotName = "工单 " + workNo + " 对应的地块";
        }
        if (plotName == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder("确认开始作业？地块：").append(plotName)
                .append("，类型：").append(workTypeName(workType))
                .append("，幅宽：").append(width).append(" 厘米");
        Double reportedArea = ToolArgs.toDouble(ToolArgs.get(arguments, REPORTED_AREA));
        if (reportedArea != null) {
            sb.append("，上报面积：").append(reportedArea).append(" 亩");
        }
        sb.append("。如需调整幅宽，直接告诉我即可。");
        return sb.toString();
    }

    private String workTypeName(Long workType) {
        if (workType == null) {
            return "未指定";
        }
        return switch (workType.intValue()) {
            case 4001 -> "耕地";
            case 4002 -> "旋耕";
            case 4003 -> "播种";
            case 4004 -> "植保";
            case 4005 -> "收割";
            case 4006 -> "秸秆还田";
            default -> "类型 " + workType;
        };
    }

    /**
     * 确认卡片结构化数据：地块、类型、幅宽（默认 200），前端据此渲染可编辑的小卡片。
     */
    @Override
    public Map<String, Object> buildConfirmDetail(Map<String, Object> arguments) {
        Long plotId = ToolArgs.toLong(ToolArgs.get(arguments, PLOT_ID));
        String workNo = ToolArgs.toText(ToolArgs.get(arguments, WORK_NO));
        Long workType = ToolArgs.toLong(ToolArgs.get(arguments, WORK_TYPE));
        Integer width = ToolArgs.toInt(ToolArgs.get(arguments, WIDTH));
        if (width == null || width <= 0) {
            width = DEFAULT_WIDTH;
        }
        if (plotId == null && workNo != null && !workNo.isBlank()) {
            plotId = workOrderService.resolvePlotIdByWorkNo(workNo);
        }
        Map<String, Object> detail = new java.util.LinkedHashMap<>();
        detail.put("type", "start_work");
        detail.put("plotId", plotId);
        detail.put("workNo", workNo);
        detail.put("plotName", plotId == null ? null : workOrderService.plotName(plotId));
        detail.put("workTypeName", workTypeName(workType));
        detail.put("width", width);
        detail.put("widthDefault", DEFAULT_WIDTH);
        Double reportedArea = ToolArgs.toDouble(ToolArgs.get(arguments, REPORTED_AREA));
        if (reportedArea != null) {
            detail.put("reportedArea", reportedArea);
        }
        return detail;
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        Long userId = SecurityUtils.getUserId();
        String userName = SecurityUtils.getUsername();

        Long plotId = ToolArgs.toLong(ToolArgs.get(arguments, PLOT_ID));
        String workNo = ToolArgs.toText(ToolArgs.get(arguments, WORK_NO));
        Long workType = ToolArgs.toLong(ToolArgs.get(arguments, WORK_TYPE));
        Integer width = ToolArgs.toInt(ToolArgs.get(arguments, WIDTH));
        // 用户未提供幅宽时默认 200 厘米
        if (width == null || width <= 0) {
            width = DEFAULT_WIDTH;
        }
        Double reportedAreaRaw = ToolArgs.toDouble(ToolArgs.get(arguments, REPORTED_AREA));
        BigDecimal reportedArea = reportedAreaRaw == null ? null : BigDecimal.valueOf(reportedAreaRaw);
        Double longitude = ToolArgs.toDouble(ToolArgs.get(arguments, LONGITUDE));
        Double latitude = ToolArgs.toDouble(ToolArgs.get(arguments, LATITUDE));

        // 未直接给数字地块编号时，用工单号（农活编号）解析地块
        if (plotId == null && workNo != null && !workNo.isBlank()) {
            plotId = workOrderService.resolvePlotIdByWorkNo(workNo);
            if (plotId == null) {
                return ToolResult.fail("未找到工单号 " + workNo + " 对应的地块，请核对后再试。");
            }
        }

        WorkOrderResult result = workOrderService.startWork(
                plotId, workType, width, reportedArea, longitude, latitude,
                String.valueOf(userId), userName, workNo);

        if (!result.success()) {
            return ToolResult.fail(result.message());
        }

        // message 已含作业单号，只补回执编号，避免模型复读时出现两遍单号
        String content = result.message()
                + "，回执编号：" + result.receiptNo()
                + (result.boundaryWarning() == null ? "" : "。" + result.boundaryWarning());
        return ToolResult.ok(content, result.receiptNo());
    }
}

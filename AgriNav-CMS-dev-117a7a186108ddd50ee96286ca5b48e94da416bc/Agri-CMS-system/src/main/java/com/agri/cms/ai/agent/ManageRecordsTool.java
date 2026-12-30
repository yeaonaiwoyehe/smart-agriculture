package com.agri.cms.ai.agent;

import com.agri.cms.ai.agent.mapper.AgentAlertMapper;
import com.agri.cms.ai.tool.AgentTool;
import com.agri.cms.ai.tool.AiSideContext;
import com.agri.cms.ai.tool.ReceiptGenerator;
import com.agri.cms.ai.tool.ToolResult;
import com.agri.cms.common.core.domain.entity.SysRole;
import com.agri.cms.common.core.domain.entity.SysUser;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.domain.AgriculturalMachinery;
import com.agri.cms.system.domain.FarmWork;
import com.agri.cms.system.domain.FarmWorkCrop;
import com.agri.cms.system.domain.FarmWorkLandPlot;
import com.agri.cms.system.domain.FarmWorkType;
import com.agri.cms.system.domain.LandPlot;
import com.agri.cms.system.domain.vo.LandPlotVO;
import com.agri.cms.system.domain.PricingRule;
import com.agri.cms.system.domain.ReviewRequest;
import com.agri.cms.system.domain.Settlement;
import com.agri.cms.system.domain.SysNotice;
import com.agri.cms.system.domain.WorkDispatch;
import com.agri.cms.system.domain.dto.AgriculturalMachineryDTO;
import com.agri.cms.system.domain.dto.FarmWorkDTO;
import com.agri.cms.system.mapper.AgriculturalMachineryInfoMapper;
import com.agri.cms.system.mapper.FarmWorkCropMapper;
import com.agri.cms.system.mapper.FarmWorkInfoMapper;
import com.agri.cms.system.mapper.FarmWorkLandPlotMapper;
import com.agri.cms.system.mapper.FarmWorkTypeMapper;
import com.agri.cms.system.mapper.LandPlotMapper;
import com.agri.cms.system.mapper.PricingRuleMapper;
import com.agri.cms.system.mapper.ReviewRequestMapper;
import com.agri.cms.system.mapper.SettlementMapper;
import com.agri.cms.system.mapper.SysRoleMapper;
import com.agri.cms.system.mapper.SysUserMapper;
import com.agri.cms.system.mapper.WorkDispatchMapper;
import com.agri.cms.system.service.AgriculturalMachineryService;
import com.agri.cms.system.service.DispatchService;
import com.agri.cms.system.service.FarmWorkService;
import com.agri.cms.system.service.ISysNoticeService;
import com.agri.cms.system.service.ISysUserService;
import com.agri.cms.system.service.LandPlotService;
import com.agri.cms.system.service.PricingRuleService;
import com.agri.cms.system.service.ReviewRequestService;
import com.agri.cms.system.service.SettlementService;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 通用业务变更工具（管理端，写操作）。
 *
 * 各业务模块的「增/改/删」统一入口：支持地块、农活、农机、单价规则、公告、机手账号的
 * create/update/delete，以及派单取消、结算生成/确认/付款、复核初核/终审、异常处理等动作。
 * 所有写操作都要经过二次确认，确认后才真正写入并生成回执编号。
 *
 * @author agrinav
 */
@Component
public class ManageRecordsTool implements AgentTool {

    private static final Logger log = LoggerFactory.getLogger(ManageRecordsTool.class);

    /** 允许放在 data 或顶层参数里的已知字段 */
    private static final List<String> KNOWN_FIELDS = List.of(
            "landName", "landType", "address", "landArea", "boundary", "centerPoint", "deptId",
            "ownerName", "ownerPhone", "measurementMethod",
            "name", "area", "endTime", "phoneNumber", "landPlotId", "workTypeId", "cropId",
            "typeId", "havingGrainCarrier", "workTypeIds", "addressPrefix", "location", "image",
            "ruleName", "workType", "unitPrice", "minArea", "maxArea", "status",
            "noticeTitle", "noticeType", "noticeContent",
            "userName", "nickName", "password", "comment", "periodType", "periodStart", "periodEnd",
            "alertType", "description", "handleResult", "remark");

    private static final List<DateTimeFormatter> DATE_TIME_FORMATS = List.of(
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd"),
            DateTimeFormatter.ISO_LOCAL_DATE_TIME);
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd"));

    private final ObjectMapper objectMapper;
    private final ReceiptGenerator receiptGenerator;
    private final LandPlotService landPlotService;
    private final LandPlotMapper landPlotMapper;
    private final FarmWorkService farmWorkService;
    private final FarmWorkInfoMapper farmWorkMapper;
    private final FarmWorkLandPlotMapper farmWorkLandPlotMapper;
    private final FarmWorkTypeMapper farmWorkTypeMapper;
    private final FarmWorkCropMapper farmWorkCropMapper;
    private final AgriculturalMachineryService machineryService;
    private final AgriculturalMachineryInfoMapper machineryMapper;
    private final PricingRuleService pricingRuleService;
    private final PricingRuleMapper pricingRuleMapper;
    private final ISysNoticeService noticeService;
    private final ISysUserService userService;
    private final SysUserMapper sysUserMapper;
    private final SysRoleMapper roleMapper;
    private final DispatchService dispatchService;
    private final WorkDispatchMapper dispatchMapper;
    private final SettlementService settlementService;
    private final SettlementMapper settlementMapper;
    private final ReviewRequestService reviewRequestService;
    private final ReviewRequestMapper reviewMapper;
    private final AgentAlertMapper alertMapper;

    public ManageRecordsTool(ObjectMapper objectMapper,
                             ReceiptGenerator receiptGenerator,
                             LandPlotService landPlotService,
                             LandPlotMapper landPlotMapper,
                             FarmWorkService farmWorkService,
                             FarmWorkInfoMapper farmWorkMapper,
                             FarmWorkLandPlotMapper farmWorkLandPlotMapper,
                             FarmWorkTypeMapper farmWorkTypeMapper,
                             FarmWorkCropMapper farmWorkCropMapper,
                             AgriculturalMachineryService machineryService,
                             AgriculturalMachineryInfoMapper machineryMapper,
                             PricingRuleService pricingRuleService,
                             PricingRuleMapper pricingRuleMapper,
                             ISysNoticeService noticeService,
                             ISysUserService userService,
                             SysUserMapper sysUserMapper,
                             SysRoleMapper roleMapper,
                             DispatchService dispatchService,
                             WorkDispatchMapper dispatchMapper,
                             SettlementService settlementService,
                             SettlementMapper settlementMapper,
                             ReviewRequestService reviewRequestService,
                             ReviewRequestMapper reviewMapper,
                             AgentAlertMapper alertMapper) {
        this.objectMapper = objectMapper;
        this.receiptGenerator = receiptGenerator;
        this.landPlotService = landPlotService;
        this.landPlotMapper = landPlotMapper;
        this.farmWorkService = farmWorkService;
        this.farmWorkMapper = farmWorkMapper;
        this.farmWorkLandPlotMapper = farmWorkLandPlotMapper;
        this.farmWorkTypeMapper = farmWorkTypeMapper;
        this.farmWorkCropMapper = farmWorkCropMapper;
        this.machineryService = machineryService;
        this.machineryMapper = machineryMapper;
        this.pricingRuleService = pricingRuleService;
        this.pricingRuleMapper = pricingRuleMapper;
        this.noticeService = noticeService;
        this.userService = userService;
        this.sysUserMapper = sysUserMapper;
        this.roleMapper = roleMapper;
        this.dispatchService = dispatchService;
        this.dispatchMapper = dispatchMapper;
        this.settlementService = settlementService;
        this.settlementMapper = settlementMapper;
        this.reviewRequestService = reviewRequestService;
        this.reviewMapper = reviewMapper;
        this.alertMapper = alertMapper;
    }

    @Override
    public String name() {
        return "manage_records";
    }

    @Override
    public String description() {
        return "对业务记录做增/改/删（管理端写操作，先展示确认卡片，用户确认后才写入）。"
                + "entity 支持：land_plot(地块)、farm_work(农活)、agricultural_machinery(农机)、pricing_rule(单价规则)、"
                + "notice(通知公告)、operator(机手账号)、dispatch(派单)、settlement(结算单)、review_request(复核申请)、"
                + "alert(异常上报)。"
                + "action 支持：create(新增)、update(修改)、delete(删除/下架)、"
                + "农机另有 remove(删除档案)/relist(重新上架)、dispatch 用 cancel(取消派单)、"
                + "settlement 用 generate(生成结算单)/confirm(确认)/pay(标记已付款)、"
                + "review_request 用 initial_pass/initial_reject(初核通过/驳回)、final_pass/final_reject(终审通过/驳回)。"
                + "id 为要操作的记录 ID（update/delete/取消/确认/审核时必填）；data 为字段对象。"
                + "常用字段：地块 landName/address/landArea/landType/deptId/ownerName/ownerPhone/boundary/centerPoint；"
                + "农活 name/area/endTime/phoneNumber/landPlotId/workTypeId；"
                + "农机 name/typeId/phoneNumber/deptId/workTypeIds/endTime/havingGrainCarrier；"
                + "单价规则 ruleName/workType/unitPrice/minArea/maxArea/status；"
                + "公告 noticeTitle/noticeType(1通知 2公告)/noticeContent/status(0正常 1关闭)；"
                + "机手 userName(手机号)/nickName/deptId/password；结算 periodType(1月 2季)/periodStart/periodEnd/phoneNumber；复核 comment；异常 status/handleResult。";
    }

    @Override
    public List<String> requiredParams() {
        return List.of("entity", "action");
    }

    @Override
    public JsonNode parametersSchema() {
        ObjectNode schema = objectMapper.createObjectNode();
        schema.put("type", "object");
        ObjectNode properties = objectMapper.createObjectNode();

        ObjectNode entity = objectMapper.createObjectNode();
        entity.put("type", "string");
        entity.put("description", "实体：land_plot/farm_work/agricultural_machinery/pricing_rule/notice/operator/dispatch/settlement/review_request/alert");
        properties.set("entity", entity);

        ObjectNode action = objectMapper.createObjectNode();
        action.put("type", "string");
        action.put("description", "动作：create/update/delete/cancel/generate/confirm/pay/initial_pass/initial_reject/final_pass/final_reject/remove/relist");
        properties.set("action", action);

        ObjectNode id = objectMapper.createObjectNode();
        id.put("type", "string");
        id.put("description", "记录 ID（修改/删除/取消/确认/审核时必填）");
        properties.set("id", id);

        ObjectNode data = objectMapper.createObjectNode();
        data.put("type", "object");
        data.put("description", "字段对象（字段见工具说明，未提及的字段不要编造）");
        ObjectNode dataProps = objectMapper.createObjectNode();
        for (String field : KNOWN_FIELDS) {
            ObjectNode prop = objectMapper.createObjectNode();
            prop.put("description", field);
            dataProps.set(field, prop);
        }
        data.set("properties", dataProps);
        properties.set("data", data);

        schema.set("properties", properties);
        schema.set("required", objectMapper.createArrayNode().add("entity").add("action"));
        return schema;
    }

    @Override
    public boolean isWriteOperation() {
        return true;
    }

    @Override
    public boolean isAdminOnly() {
        return true;
    }

    @Override
    public List<String> sides() {
        return List.of(AiSideContext.ADMIN);
    }

    @Override
    public String validateForWrite(Map<String, Object> arguments) {
        try {
            String entity = normalizeEntity(text(arguments, "entity"));
            String action = normalizeAction(text(arguments, "action"));
            Map<String, Object> data = collectData(arguments);
            String id = text(arguments, "id");
            if (!supported(entity, action)) {
                return "不支持的操作：" + entity + " 不支持 " + action + "。";
            }
            boolean needsId = List.of("update", "delete", "remove", "relist", "cancel", "confirm", "pay",
                    "initial_pass", "initial_reject", "final_pass", "final_reject").contains(action);
            if (needsId && (id == null || id.isBlank())) {
                return "请提供要操作记录的 ID。";
            }
            switch (entity) {
                case "land_plot" -> {
                    if ("create".equals(action)) {
                        require(data, "landName", "address", "landArea", "boundary", "centerPoint");
                    }
                }
                case "farm_work" -> {
                    if ("create".equals(action)) {
                        require(data, "name", "area", "endTime");
                    }
                }
                case "agricultural_machinery" -> {
                    if ("create".equals(action)) {
                        require(data, "name", "typeId", "phoneNumber");
                    }
                }
                case "pricing_rule" -> {
                    if ("create".equals(action)) {
                        require(data, "ruleName", "workType", "unitPrice");
                    }
                }
                case "notice" -> {
                    if ("create".equals(action)) {
                        require(data, "noticeTitle", "noticeContent");
                    }
                }
                case "operator" -> {
                    if ("create".equals(action)) {
                        require(data, "userName", "nickName", "deptId");
                    }
                }
                case "settlement" -> {
                    if ("generate".equals(action)) {
                        require(data, "periodType", "periodStart", "periodEnd", "phoneNumber");
                    }
                }
                default -> {
                    // 其他实体没有额外前置校验
                }
            }
            return null;
        } catch (Exception e) {
            if (e instanceof IllegalArgumentException) {
                return e.getMessage();
            }
            return "参数校验失败：" + e.getMessage();
        }
    }

    @Override
    public String buildSummary(Map<String, Object> arguments) {
        try {
            String entity = normalizeEntity(text(arguments, "entity"));
            String action = normalizeAction(text(arguments, "action"));
            Map<String, Object> data = collectData(arguments);
            String id = text(arguments, "id");
            StringBuilder sb = new StringBuilder("确认").append(actionLabel(action)).append(entityLabel(entity)).append("？\n");
            String desc = describeRecord(entity, id);
            if (desc != null) {
                sb.append("- 对象：").append(desc).append("\n");
            }
            String details = summarizeFields(data);
            if (!details.isBlank()) {
                if ("create".equals(action) || "generate".equals(action)) {
                    sb.append("- 内容：").append(details).append("\n");
                } else {
                    sb.append("- 变更：").append(details).append("\n");
                }
            }
            if ("delete".equals(action) && !"agricultural_machinery".equals(entity) && !"operator".equals(entity)) {
                sb.append("- 注意：删除/下架后会影响后续派单与统计，请确认。\n");
            }
            sb.append("确认后将立即写入业务数据。");
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public Map<String, Object> buildConfirmDetail(Map<String, Object> arguments) {
        try {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("type", "manage_records");
            detail.put("entity", normalizeEntity(text(arguments, "entity")));
            detail.put("action", normalizeAction(text(arguments, "action")));
            detail.put("id", text(arguments, "id"));
            detail.put("data", collectData(arguments));
            return detail;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        String entity = normalizeEntity(text(arguments, "entity"));
        String action = normalizeAction(text(arguments, "action"));
        Map<String, Object> data = collectData(arguments);
        String idText = text(arguments, "id");
        Long id = parseLong(idText);
        String receipt = receiptGenerator.next();
        try {
            String message = switch (entity) {
                case "land_plot" -> manageLandPlot(action, id, data);
                case "farm_work" -> manageFarmWork(action, idText, data);
                case "agricultural_machinery" -> manageMachinery(action, idText, data);
                case "pricing_rule" -> managePricingRule(action, id, data);
                case "notice" -> manageNotice(action, id, data);
                case "operator" -> manageOperator(action, id, data);
                case "dispatch" -> manageDispatch(action, id);
                case "settlement" -> manageSettlement(action, id, data);
                case "review_request" -> manageReview(action, id, data);
                case "alert" -> manageAlert(action, id, data);
                default -> throw new IllegalArgumentException("不支持的业务对象「" + entity + "」。");
            };
            return ToolResult.ok(message + "，回执编号：" + receipt, receipt);
        } catch (IllegalArgumentException | ServiceException e) {
            return ToolResult.fail(e.getMessage());
        } catch (Exception e) {
            log.warn("[manage_records] 操作失败 entity={} action={} err={}", entity, action, e.getMessage(), e);
            return ToolResult.fail("操作失败：" + (e.getMessage() == null ? "系统异常，请稍后重试" : e.getMessage()));
        }
    }

    /* ==================== 各实体 ==================== */

    private String manageLandPlot(String action, Long id, Map<String, Object> data) {
        switch (action) {
            case "create" -> {
                LandPlotVO vo = new LandPlotVO();
                vo.setLandName(requiredText(data, "landName"));
                vo.setLandType(optText(data, "landType", "耕地"));
                vo.setAddress(requiredText(data, "address"));
                vo.setLandArea(Float.valueOf(String.valueOf(required(data, "landArea"))));
                vo.setBoundary(requiredText(data, "boundary"));
                vo.setCenterPoint(requiredText(data, "centerPoint"));
                vo.setMeasurementMethod(optText(data, "measurementMethod", "地图描边"));
                vo.setDeptId(lng(data, "deptId"));
                vo.setOwnerName(text(data, "ownerName"));
                vo.setOwnerPhone(text(data, "ownerPhone"));
                landPlotService.addLandPlot(vo, null);
                return "已创建地块「" + vo.getLandName() + "」";
            }
            case "update" -> {
                LandPlot existing = landPlotMapper.selectById(id);
                if (existing == null) {
                    throw new IllegalArgumentException("地块 " + id + " 不存在");
                }
                LandPlot update = new LandPlot();
                update.setId(id);
                if (data.containsKey("landName")) update.setLandName(text(data, "landName"));
                if (data.containsKey("landType")) update.setLandType(text(data, "landType"));
                if (data.containsKey("address")) update.setAddress(text(data, "address"));
                if (data.containsKey("landArea")) update.setLandArea(Float.valueOf(String.valueOf(data.get("landArea"))));
                if (data.containsKey("deptId")) update.setDeptId(lng(data, "deptId"));
                if (data.containsKey("ownerName")) update.setOwnerName(text(data, "ownerName"));
                if (data.containsKey("ownerPhone")) update.setOwnerPhone(text(data, "ownerPhone"));
                update.setUpdateBy(String.valueOf(SecurityUtils.getUserId()));
                update.setUpdateTime(LocalDateTime.now());
                landPlotMapper.updateById(update);
                return "已更新地块「" + (existing.getLandName() == null ? id : existing.getLandName()) + "」";
            }
            case "delete" -> {
                LandPlot existing = landPlotMapper.selectById(id);
                if (existing == null) {
                    throw new IllegalArgumentException("地块 " + id + " 不存在");
                }
                landPlotService.deleteById(String.valueOf(id));
                return "已删除地块「" + (existing.getLandName() == null ? id : existing.getLandName()) + "」";
            }
            default -> throw new IllegalArgumentException("地块只支持 create/update/delete（边界需在地块管理地图页调整）。");
        }
    }

    private String manageFarmWork(String action, String id, Map<String, Object> data) {
        switch (action) {
            case "create" -> {
                FarmWorkDTO dto = new FarmWorkDTO();
                dto.setName(requiredText(data, "name"));
                dto.setArea(new BigDecimal(String.valueOf(required(data, "area"))));
                dto.setEndTime(requiredDateTime(data, "endTime"));
                dto.setPhoneNumber(text(data, "phoneNumber"));
                dto.setLandPlotId(strList(data, "landPlotId"));
                dto.setWorkTypeId(longList(data, "workTypeId"));
                dto.setCropId(longList(data, "cropId"));
                String uid = String.valueOf(SecurityUtils.getUserId());
                farmWorkService.insert(dto, uid);
                FarmWork created = farmWorkMapper.selectOne(new LambdaQueryWrapper<FarmWork>()
                        .eq(FarmWork::getCreateBy, uid)
                        .eq(FarmWork::getName, dto.getName())
                        .orderByDesc(FarmWork::getCreateTime)
                        .last("limit 1"));
                return "已创建农活「" + dto.getName() + "」"
                        + (created == null ? "" : "（ID：" + created.getId() + "）");
            }
            case "update" -> {
                FarmWork existing = farmWorkMapper.selectById(id);
                if (existing == null) {
                    throw new IllegalArgumentException("农活 " + id + " 不存在");
                }
                FarmWorkDTO dto = new FarmWorkDTO();
                dto.setId(id);
                dto.setName(data.containsKey("name") ? text(data, "name") : existing.getName());
                dto.setArea(data.containsKey("area") ? new BigDecimal(String.valueOf(data.get("area"))) : existing.getArea());
                dto.setEndTime(data.containsKey("endTime") ? requiredDateTime(data, "endTime") : existing.getEndTime());
                dto.setPhoneNumber(data.containsKey("phoneNumber") ? text(data, "phoneNumber") : existing.getPhoneNumber());
                dto.setLandPlotId(data.containsKey("landPlotId") ? strList(data, "landPlotId") : existingPlotIds(id));
                dto.setWorkTypeId(data.containsKey("workTypeId") ? longList(data, "workTypeId") : existingWorkTypeIds(id));
                dto.setCropId(data.containsKey("cropId") ? longList(data, "cropId") : existingCropIds(id));
                farmWorkService.update(dto, String.valueOf(SecurityUtils.getUserId()));
                return "已更新农活「" + dto.getName() + "」";
            }
            case "delete" -> {
                FarmWork existing = farmWorkMapper.selectById(id);
                if (existing == null) {
                    throw new IllegalArgumentException("农活 " + id + " 不存在");
                }
                farmWorkService.deleteById(id);
                return "已下架农活「" + existing.getName() + "」";
            }
            case "update_status" -> {
                // 预留：暂不支持直接改状态，避免绕过占用/截止校验
                throw new IllegalArgumentException("农活状态由派单/作业流程自动维护，不支持直接改状态。");
            }
            default -> throw new IllegalArgumentException("农活只支持 create/update/delete。");
        }
    }

    private List<String> existingPlotIds(String farmWorkId) {
        return farmWorkLandPlotMapper.selectList(new LambdaQueryWrapper<FarmWorkLandPlot>()
                        .eq(FarmWorkLandPlot::getFarmWorkId, farmWorkId))
                .stream().map(r -> String.valueOf(r.getLandPlotId())).toList();
    }

    private List<Long> existingWorkTypeIds(String farmWorkId) {
        return farmWorkTypeMapper.selectList(new LambdaQueryWrapper<FarmWorkType>()
                        .eq(FarmWorkType::getFarmWorkId, farmWorkId))
                .stream().map(FarmWorkType::getWorkTypeId).toList();
    }

    private List<Long> existingCropIds(String farmWorkId) {
        return farmWorkCropMapper.selectList(new LambdaQueryWrapper<FarmWorkCrop>()
                        .eq(FarmWorkCrop::getFarmWorkId, farmWorkId))
                .stream().map(FarmWorkCrop::getCropId).toList();
    }

    private String manageMachinery(String action, String id, Map<String, Object> data) {
        switch (action) {
            case "create" -> {
                AgriculturalMachineryDTO dto = new AgriculturalMachineryDTO();
                dto.setName(requiredText(data, "name"));
                dto.setTypeId(requiredText(data, "typeId"));
                dto.setPhoneNumber(requiredText(data, "phoneNumber"));
                dto.setDeptId(lng(data, "deptId"));
                dto.setWorkTypeIds(longList(data, "workTypeIds"));
                dto.setCropId(longList(data, "cropId"));
                dto.setLocation(strList(data, "location"));
                dto.setImage(strList(data, "image"));
                dto.setAddressPrefix(text(data, "addressPrefix"));
                dto.setHavingGrainCarrier(bool(data, "havingGrainCarrier"));
                dto.setEndTime(dateTime(data, "endTime"));
                String uid = String.valueOf(SecurityUtils.getUserId());
                machineryService.insert(dto, uid);
                AgriculturalMachinery created = machineryMapper.selectOne(
                        new LambdaQueryWrapper<AgriculturalMachinery>()
                                .eq(AgriculturalMachinery::getCreateBy, uid)
                                .eq(AgriculturalMachinery::getName, dto.getName())
                                .orderByDesc(AgriculturalMachinery::getCreateTime)
                                .last("limit 1"));
                return "已创建农机「" + dto.getName() + "」"
                        + (created == null ? "" : "（ID：" + created.getId() + "）");
            }
            case "update" -> {
                AgriculturalMachinery existing = machineryMapper.selectById(id);
                if (existing == null) {
                    throw new IllegalArgumentException("农机 " + id + " 不存在");
                }
                AgriculturalMachinery update = new AgriculturalMachinery();
                update.setId(id);
                if (data.containsKey("name")) update.setName(text(data, "name"));
                if (data.containsKey("typeId")) update.setTypeId(text(data, "typeId"));
                if (data.containsKey("phoneNumber")) update.setPhoneNumber(text(data, "phoneNumber"));
                if (data.containsKey("deptId")) update.setDeptId(lng(data, "deptId"));
                if (data.containsKey("endTime")) update.setEndTime(dateTime(data, "endTime"));
                if (data.containsKey("havingGrainCarrier")) update.setHavingGrainCarrier(bool(data, "havingGrainCarrier"));
                if (data.containsKey("workTypeIds")) {
                    update.setWorkTypeIds(String.join(",", strList(data, "workTypeIds")));
                }
                update.setUpdateBy(String.valueOf(SecurityUtils.getUserId()));
                update.setUpdateTime(LocalDateTime.now());
                machineryMapper.updateById(update);
                return "已更新农机「" + (existing.getName() == null ? id : existing.getName()) + "」";
            }
            case "delete" -> {
                AgriculturalMachinery existing = machineryMapper.selectById(id);
                if (existing == null) {
                    throw new IllegalArgumentException("农机 " + id + " 不存在");
                }
                machineryService.delete(id);
                return "已下架农机「" + existing.getName() + "」";
            }
            case "remove" -> {
                AgriculturalMachinery existing = machineryMapper.selectById(id);
                if (existing == null) {
                    throw new IllegalArgumentException("农机 " + id + " 不存在");
                }
                machineryService.remove(id);
                return "已删除农机档案「" + existing.getName() + "」";
            }
            case "relist" -> {
                AgriculturalMachinery existing = machineryMapper.selectById(id);
                if (existing == null) {
                    throw new IllegalArgumentException("农机 " + id + " 不存在");
                }
                machineryService.relist(id);
                return "已重新上架农机「" + existing.getName() + "」";
            }
            default -> throw new IllegalArgumentException("农机支持 create/update/delete(下架)/remove(删除档案)/relist(上架)。");
        }
    }

    private String managePricingRule(String action, Long id, Map<String, Object> data) {
        switch (action) {
            case "create" -> {
                PricingRule rule = new PricingRule();
                rule.setRuleName(requiredText(data, "ruleName"));
                rule.setWorkType(lng(data, "workType"));
                rule.setUnitPrice(new BigDecimal(String.valueOf(required(data, "unitPrice"))));
                rule.setMinArea(dec(data, "minArea"));
                rule.setMaxArea(dec(data, "maxArea"));
                if (data.containsKey("status")) rule.setStatus(shortVal(data, "status"));
                pricingRuleService.insert(rule, SecurityUtils.getUsername());
                return "已新增单价规则「" + rule.getRuleName() + "」";
            }
            case "update" -> {
                PricingRule existing = pricingRuleMapper.selectById(id);
                if (existing == null) {
                    throw new IllegalArgumentException("单价规则 " + id + " 不存在");
                }
                if (data.containsKey("ruleName")) existing.setRuleName(text(data, "ruleName"));
                if (data.containsKey("workType")) existing.setWorkType(lng(data, "workType"));
                if (data.containsKey("unitPrice")) existing.setUnitPrice(new BigDecimal(String.valueOf(data.get("unitPrice"))));
                if (data.containsKey("minArea")) existing.setMinArea(dec(data, "minArea"));
                if (data.containsKey("maxArea")) existing.setMaxArea(dec(data, "maxArea"));
                if (data.containsKey("status")) existing.setStatus(shortVal(data, "status"));
                pricingRuleService.update(existing, SecurityUtils.getUsername());
                return "已更新单价规则「" + existing.getRuleName() + "」";
            }
            case "delete" -> {
                PricingRule existing = pricingRuleMapper.selectById(id);
                if (existing == null) {
                    throw new IllegalArgumentException("单价规则 " + id + " 不存在");
                }
                pricingRuleService.deleteByIds(new Long[]{id});
                return "已删除单价规则「" + existing.getRuleName() + "」";
            }
            default -> throw new IllegalArgumentException("单价规则支持 create/update/delete。");
        }
    }

    private String manageNotice(String action, Long id, Map<String, Object> data) {
        switch (action) {
            case "create" -> {
                SysNotice notice = new SysNotice();
                notice.setNoticeTitle(requiredText(data, "noticeTitle"));
                notice.setNoticeType(optText(data, "noticeType", "1"));
                notice.setNoticeContent(requiredText(data, "noticeContent"));
                notice.setStatus(optText(data, "status", "0"));
                notice.setCreateBy(SecurityUtils.getUsername());
                notice.setCreateTime(new java.util.Date());
                noticeService.insertNotice(notice);
                return "已发布公告「" + notice.getNoticeTitle() + "」";
            }
            case "update" -> {
                SysNotice existing = noticeService.selectNoticeById(id);
                if (existing == null) {
                    throw new IllegalArgumentException("公告 " + id + " 不存在");
                }
                if (data.containsKey("noticeTitle")) existing.setNoticeTitle(text(data, "noticeTitle"));
                if (data.containsKey("noticeType")) existing.setNoticeType(text(data, "noticeType"));
                if (data.containsKey("noticeContent")) existing.setNoticeContent(text(data, "noticeContent"));
                if (data.containsKey("status")) existing.setStatus(text(data, "status"));
                existing.setUpdateBy(SecurityUtils.getUsername());
                noticeService.updateNotice(existing);
                return "已更新公告「" + existing.getNoticeTitle() + "」";
            }
            case "delete" -> {
                SysNotice existing = noticeService.selectNoticeById(id);
                if (existing == null) {
                    throw new IllegalArgumentException("公告 " + id + " 不存在");
                }
                noticeService.deleteNoticeById(id);
                return "已删除公告「" + existing.getNoticeTitle() + "」";
            }
            default -> throw new IllegalArgumentException("公告支持 create/update/delete。");
        }
    }

    private String manageOperator(String action, Long id, Map<String, Object> data) {
        Long operatorRoleId = operatorRoleId();
        switch (action) {
            case "create" -> {
                String phone = requiredText(data, "userName");
                if (sysUserMapper.selectUserByPhoneNumber(phone) != null) {
                    throw new IllegalArgumentException("手机号 " + phone + " 已存在，不能重复创建机手。");
                }
                String preset = text(data, "password");
                String password = preset != null && !preset.isBlank()
                        ? preset : phone.substring(Math.max(0, phone.length() - 8));
                SysUser user = new SysUser();
                user.setUserName(phone);
                user.setNickName(requiredText(data, "nickName"));
                user.setPhonenumber(phone);
                user.setDeptId(lng(data, "deptId"));
                if (data.containsKey("status")) user.setStatus(text(data, "status"));
                else user.setStatus("0");
                user.setPassword(SecurityUtils.encryptPassword(password));
                user.setRoleIds(new Long[]{operatorRoleId});
                user.setPostIds(new Long[]{});
                user.setCreateBy(SecurityUtils.getUsername());
                user.setCreateTime(new java.util.Date());
                userService.insertUser(user);
                return "已创建机手「" + user.getNickName() + "」（账号 " + phone + "）";
            }
            case "update" -> {
                SysUser existing = sysUserMapper.selectUserById(id);
                if (existing == null) {
                    throw new IllegalArgumentException("机手 " + id + " 不存在");
                }
                if (!isOperator(id)) {
                    throw new IllegalArgumentException("用户 " + id + " 不是机手账号，不能按机手维护。");
                }
                if (data.containsKey("nickName")) existing.setNickName(text(data, "nickName"));
                if (data.containsKey("deptId")) existing.setDeptId(lng(data, "deptId"));
                if (data.containsKey("status")) existing.setStatus(text(data, "status"));
                String preset = text(data, "password");
                if (preset != null && !preset.isBlank()) {
                    existing.setPassword(SecurityUtils.encryptPassword(preset));
                }
                List<Long> roleIds = roleMapper.selectRoleListByUserId(id);
                existing.setRoleIds(roleIds == null ? new Long[]{operatorRoleId} : roleIds.toArray(new Long[0]));
                existing.setPostIds(new Long[]{});
                existing.setUpdateBy(SecurityUtils.getUsername());
                userService.updateUser(existing);
                return "已更新机手「" + existing.getNickName() + "」";
            }
            case "delete" -> {
                SysUser existing = sysUserMapper.selectUserById(id);
                if (existing == null) {
                    throw new IllegalArgumentException("机手 " + id + " 不存在");
                }
                if (!isOperator(id)) {
                    throw new IllegalArgumentException("用户 " + id + " 不是机手账号，不能按机手删除。");
                }
                if (id.equals(SecurityUtils.getUserId())) {
                    throw new IllegalArgumentException("不能删除当前登录账号。");
                }
                userService.deleteUserById(id);
                return "已删除机手「" + existing.getNickName() + "」";
            }
            default -> throw new IllegalArgumentException("机手支持 create/update/delete。");
        }
    }

    private boolean isOperator(Long userId) {
        if (userId == null) {
            return false;
        }
        try {
            List<SysRole> roles = roleMapper.selectRolePermissionByUserId(userId);
            return roles != null && roles.stream().anyMatch(r -> "operator".equals(r.getRoleKey()));
        } catch (Exception e) {
            return false;
        }
    }
    private Long operatorRoleId() {
        List<SysRole> roles = roleMapper.selectRoleList(new SysRole());
        if (roles != null) {
            for (SysRole role : roles) {
                if ("operator".equals(role.getRoleKey())) {
                    return role.getRoleId();
                }
            }
        }
        throw new IllegalStateException("系统缺少机手角色(operator)，无法维护机手账号。");
    }

    private String manageDispatch(String action, Long id) {
        WorkDispatch dispatch = dispatchMapper.selectById(id);
        if (dispatch == null) {
            throw new IllegalArgumentException("派单 " + id + " 不存在");
        }
        if ("cancel".equals(action)) {
            dispatchService.cancel(id, SecurityUtils.getUsername());
            return "已取消派单 " + dispatch.getDispatchNo()
                    + "（农活「" + dispatch.getFarmWorkName() + "」，机手 "
                    + (dispatch.getAssigneeNick() == null ? dispatch.getAssigneeName() : dispatch.getAssigneeNick()) + "）";
        }
        throw new IllegalArgumentException("派单支持 cancel(取消派单)；新增派单请用 dispatch_work 工具。");
    }

    private String manageSettlement(String action, Long id, Map<String, Object> data) {
        switch (action) {
            case "generate" -> {
                Short periodType = shortVal(data, "periodType");
                LocalDate start = requiredDate(data, "periodStart");
                LocalDate end = requiredDate(data, "periodEnd");
                String phone = requiredText(data, "phoneNumber");
                Settlement settlement = settlementService.generate(periodType, start, end, phone, SecurityUtils.getUsername());
                return "已生成结算单" + (settlement == null ? "" : " " + settlement.getSettlementNo()
                        + "（金额 " + settlement.getTotalAmount() + " 元）");
            }
            case "confirm" -> {
                Settlement s = settlementMapper.selectById(id);
                if (s == null) throw new IllegalArgumentException("结算单 " + id + " 不存在");
                settlementService.updateStatus(id, (short) 1);
                return "已确认结算单 " + s.getSettlementNo();
            }
            case "pay" -> {
                Settlement s = settlementMapper.selectById(id);
                if (s == null) throw new IllegalArgumentException("结算单 " + id + " 不存在");
                settlementService.updateStatus(id, (short) 2);
                return "已标记结算单 " + s.getSettlementNo() + " 为已付款";
            }
            default -> throw new IllegalArgumentException("结算单支持 generate/confirm/pay（查询用 query_records）。");
        }
    }

    private String manageReview(String action, Long id, Map<String, Object> data) {
        ReviewRequest request = reviewMapper.selectById(id);
        if (request == null) {
            throw new IllegalArgumentException("复核申请 " + id + " 不存在");
        }
        String comment = text(data, "comment");
        String reviewer = SecurityUtils.getUsername();
        switch (action) {
            case "initial_pass" -> reviewRequestService.initialReview(id, true, comment, reviewer);
            case "initial_reject" -> reviewRequestService.initialReview(id, false, comment, reviewer);
            case "final_pass" -> reviewRequestService.finalReview(id, true, comment, reviewer);
            case "final_reject" -> reviewRequestService.finalReview(id, false, comment, reviewer);
            default -> throw new IllegalArgumentException("复核支持 initial_pass/initial_reject/final_pass/final_reject。");
        }
        return "已处理复核单 " + request.getReviewNo() + "：" + actionLabel(action);
    }

    private String manageAlert(String action, Long id, Map<String, Object> data) {
        AgentAlert alert = alertMapper.selectById(id);
        if (alert == null) {
            throw new IllegalArgumentException("异常记录 " + id + " 不存在");
        }
        switch (action) {
            case "update" -> {
                if (data.containsKey("status")) alert.setStatus(text(data, "status"));
                if (data.containsKey("handleResult")) alert.setHandleResult(text(data, "handleResult"));
                if (data.containsKey("handlerName")) alert.setHandlerName(text(data, "handlerName"));
                else if (data.containsKey("status") || data.containsKey("handleResult")) {
                    alert.setHandlerName(SecurityUtils.getUsername());
                }
                alert.setHandleTime(LocalDateTime.now());
                alertMapper.updateById(alert);
                return "已更新异常记录 " + alert.getAlertNo();
            }
            case "delete" -> {
                alertMapper.deleteById(id);
                return "已删除异常记录 " + alert.getAlertNo();
            }
            default -> throw new IllegalArgumentException("异常上报支持 update(处理状态/结果)/delete。");
        }
    }

    /* ==================== 工具方法 ==================== */

    private static boolean supported(String entity, String action) {
        return switch (entity) {
            case "land_plot", "farm_work", "pricing_rule", "notice" ->
                    List.of("create", "update", "delete").contains(action);
            case "agricultural_machinery" ->
                    List.of("create", "update", "delete", "remove", "relist").contains(action);
            case "operator" -> List.of("create", "update", "delete").contains(action);
            case "dispatch" -> "cancel".equals(action);
            case "settlement" -> List.of("generate", "confirm", "pay").contains(action);
            case "review_request" -> List.of("initial_pass", "initial_reject", "final_pass", "final_reject").contains(action);
            case "alert" -> List.of("update", "delete").contains(action);
            default -> false;
        };
    }

    private String describeRecord(String entity, String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        try {
            switch (entity) {
                case "land_plot" -> {
                    LandPlot p = landPlotMapper.selectById(parseLong(id));
                    return p == null ? null : "地块「" + p.getLandName() + "」";
                }
                case "farm_work" -> {
                    FarmWork w = farmWorkMapper.selectById(id);
                    return w == null ? null : "农活「" + w.getName() + "」";
                }
                case "agricultural_machinery" -> {
                    AgriculturalMachinery m = machineryMapper.selectById(id);
                    return m == null ? null : "农机「" + m.getName() + "」";
                }
                case "pricing_rule" -> {
                    PricingRule r = pricingRuleMapper.selectById(parseLong(id));
                    return r == null ? null : "单价规则「" + r.getRuleName() + "」";
                }
                case "notice" -> {
                    SysNotice n = noticeService.selectNoticeById(parseLong(id));
                    return n == null ? null : "公告「" + n.getNoticeTitle() + "」";
                }
                case "operator", "user" -> {
                    SysUser u = sysUserMapper.selectUserById(parseLong(id));
                    return u == null ? null : "用户「" + u.getNickName() + "」（" + u.getUserName() + "）";
                }
                case "dispatch" -> {
                    WorkDispatch d = dispatchMapper.selectById(parseLong(id));
                    return d == null ? null : "派单 " + d.getDispatchNo() + "（" + d.getFarmWorkName() + "）";
                }
                case "settlement" -> {
                    Settlement s = settlementMapper.selectById(parseLong(id));
                    return s == null ? null : "结算单 " + s.getSettlementNo();
                }
                case "review_request" -> {
                    ReviewRequest r = reviewMapper.selectById(parseLong(id));
                    return r == null ? null : "复核单 " + r.getReviewNo();
                }
                case "alert" -> {
                    AgentAlert a = alertMapper.selectById(parseLong(id));
                    return a == null ? null : "异常 " + a.getAlertNo();
                }
                default -> {
                    return null;
                }
            }
        } catch (Exception e) {
            return null;
        }
    }

    private static Map<String, Object> keepSummaryFields(Map<String, Object> data) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : data.entrySet()) {
            String k = e.getKey();
            if ("password".equalsIgnoreCase(k)) {
                out.put(k, "******");
            } else {
                out.put(k, e.getValue());
            }
        }
        return out;
    }

    /**
     * 把待写入的业务字段转成面向管理人员的口语化摘要，避免在确认文案里
     * 暴露字段名、JSON 或内部参数。
     */
    private String summarizeFields(Map<String, Object> data) {
        if (data == null || data.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Object> e : keepSummaryFields(data).entrySet()) {
            String label = summaryFieldLabel(e.getKey());
            if (label == null) {
                continue;
            }
            String value = summaryValueText(e.getKey(), e.getValue());
            if (value.isBlank()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("；");
            }
            sb.append(label).append("：").append(value);
        }
        return sb.toString();
    }

    private String summaryFieldLabel(String field) {
        if (field == null) {
            return null;
        }
        return switch (field) {
            case "name" -> "名称";
            case "landName" -> "地块名称";
            case "landType" -> "地块类型";
            case "address" -> "地址";
            case "addressPrefix" -> "地址前缀";
            case "landArea" -> "地块面积（亩）";
            case "area" -> "作业面积（亩）";
            case "endTime" -> "截止时间";
            case "phoneNumber" -> "联系电话";
            case "workTypeId" -> "作业类型";
            case "workType" -> "作业类型";
            case "cropId" -> "作物";
            case "typeId" -> "类型";
            case "workTypeIds" -> "作业类型";
            case "ownerName" -> "户主";
            case "ownerPhone" -> "户主电话";
            case "measurementMethod" -> "测量方式";
            case "location" -> "位置";
            case "ruleName" -> "规则名称";
            case "unitPrice" -> "单价（元/亩）";
            case "minArea" -> "最小面积（亩）";
            case "maxArea" -> "最大面积（亩）";
            case "status" -> "状态";
            case "noticeTitle" -> "公告标题";
            case "noticeType" -> "公告类型";
            case "noticeContent" -> "公告内容";
            case "userName" -> "登录账号";
            case "nickName" -> "昵称";
            case "password" -> "密码";
            case "comment" -> "备注";
            case "periodType" -> "周期类型";
            case "periodStart" -> "开始时间";
            case "periodEnd" -> "结束时间";
            case "alertType" -> "异常类型";
            case "description" -> "异常描述";
            case "handleResult" -> "处理结果";
            case "remark" -> "备注";
            case "landPlotId" -> "关联地块";
            case "deptId" -> "所属片区";
            case "havingGrainCarrier" -> "带粮仓";
            default -> null;
        };
    }

    private String summaryValueText(String field, Object value) {
        if (value == null) {
            return "";
        }
        if ("password".equals(field)) {
            return "已设置";
        }
        if (field.endsWith("Id") || field.endsWith("Ids")) {
            if (value instanceof Collection<?> c) {
                return c.isEmpty() ? "" : "已选择 " + c.size() + " 项";
            }
            return "已选择";
        }
        String text;
        if (value instanceof Collection<?> c) {
            StringBuilder joined = new StringBuilder();
            for (Object item : c) {
                if (item == null) {
                    continue;
                }
                if (joined.length() > 0) {
                    joined.append("、");
                }
                joined.append(item);
            }
            text = joined.toString();
        } else if (value instanceof Map<?, ?>) {
            text = "已填写";
        } else {
            text = String.valueOf(value);
        }
        text = text.replaceAll("\\s+", " ").trim();
        if (text.length() > 120) {
            text = text.substring(0, 120) + "…";
        }
        return text;
    }

    private Map<String, Object> collectData(Map<String, Object> arguments) {
        Map<String, Object> data = new LinkedHashMap<>();
        Object d = arguments == null ? null : arguments.get("data");
        if (d instanceof Map<?, ?> dm) {
            for (Map.Entry<?, ?> e : dm.entrySet()) {
                data.put(String.valueOf(e.getKey()), e.getValue());
            }
        }
        for (String field : KNOWN_FIELDS) {
            if (!data.containsKey(field) && arguments != null && arguments.containsKey(field)) {
                data.put(field, arguments.get(field));
            }
        }
        return data;
    }

    private static String normalizeEntity(String raw) {
        String e = raw == null ? "" : raw.trim().toLowerCase();
        return switch (e) {
            case "land", "land_plot", "landplot", "plot", "地块" -> "land_plot";
            case "farm_work", "farmwork", "work", "task", "农活", "作业需求" -> "farm_work";
            case "agricultural_machinery", "machinery", "machine", "农机" -> "agricultural_machinery";
            case "pricing_rule", "pricingrule", "pricing", "单价", "单价规则" -> "pricing_rule";
            case "dispatch", "派单" -> "dispatch";
            case "settlement", "settle", "结算", "结算单" -> "settlement";
            case "review_request", "review", "reviewrequest", "复核", "复核申请" -> "review_request";
            case "notice", "announcement", "公告", "通知公告" -> "notice";
            case "operator", "operators", "机手" -> "operator";
            case "user", "users", "用户", "系统用户" -> "user";
            case "alert", "异常", "异常上报" -> "alert";
            default -> e;
        };
    }

    private static String normalizeAction(String raw) {
        String a = raw == null ? "" : raw.trim().toLowerCase();
        return switch (a) {
            case "add", "insert", "new" -> "create";
            case "edit", "modify", "save" -> "update";
            case "del", "remove_record", "下架" -> "delete";
            case "上架" -> "relist";
            case "取消派单", "取消" -> "cancel";
            case "生成", "生成结算单" -> "generate";
            case "确认", "确认结算" -> "confirm";
            case "付款", "标记付款", "已付款" -> "pay";
            case "初核通过" -> "initial_pass";
            case "初核驳回" -> "initial_reject";
            case "终审通过" -> "final_pass";
            case "终审驳回" -> "final_reject";
            default -> a;
        };
    }

    private static String entityLabel(String entity) {
        return switch (entity) {
            case "land_plot" -> "地块";
            case "farm_work" -> "农活";
            case "agricultural_machinery" -> "农机";
            case "pricing_rule" -> "单价规则";
            case "dispatch" -> "派单";
            case "settlement" -> "结算单";
            case "review_request" -> "复核申请";
            case "notice" -> "公告";
            case "operator" -> "机手";
            case "alert" -> "异常上报";
            default -> entity;
        };
    }

    private static String actionLabel(String action) {
        return switch (action) {
            case "create" -> "新增";
            case "update" -> "修改";
            case "delete" -> "删除/下架";
            case "remove" -> "删除档案";
            case "relist" -> "重新上架";
            case "cancel" -> "取消";
            case "generate" -> "生成";
            case "confirm" -> "确认";
            case "pay" -> "标记付款";
            case "initial_pass" -> "初核通过";
            case "initial_reject" -> "初核驳回";
            case "final_pass" -> "终审通过";
            case "final_reject" -> "终审驳回";
            default -> action;
        };
    }

    private void require(Map<String, Object> data, String... fields) {
        List<String> missing = new ArrayList<>();
        for (String field : fields) {
            Object v = data.get(field);
            if (v == null || (v instanceof String s && s.isBlank())) {
                missing.add(field);
            }
        }
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("缺少必要字段：" + String.join("、", missing) + "。");
        }
    }

    private static String text(Map<String, Object> data, String key) {
        if (data == null) {
            return null;
        }
        Object v = data.get(key);
        if (v == null) {
            return null;
        }
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    private static String rawText(Map<String, Object> arguments, String key) {
        if (arguments == null) {
            return null;
        }
        Object v = arguments.get(key);
        return v == null ? null : String.valueOf(v).trim();
    }

    private static String requiredText(Map<String, Object> data, String key) {
        String v = text(data, key);
        if (v == null) {
            throw new IllegalArgumentException("缺少必要字段：" + key);
        }
        return v;
    }

    private static String optText(Map<String, Object> data, String key, String def) {
        String v = text(data, key);
        return v == null ? def : v;
    }

    private static Object required(Map<String, Object> data, String key) {
        Object v = data.get(key);
        if (v == null || (v instanceof String s && s.isBlank())) {
            throw new IllegalArgumentException("缺少必要字段：" + key);
        }
        return v;
    }

    private static LocalDateTime requiredDateTime(Map<String, Object> data, String key) {
        LocalDateTime dt = dateTime(data, key);
        if (dt == null) {
            throw new IllegalArgumentException("时间字段 " + key + " 格式无法识别，请用 2027-01-05 18:00 这样的格式。");
        }
        return dt;
    }

    private static LocalDateTime dateTime(Map<String, Object> data, String key) {
        String raw = text(data, key);
        return raw == null ? null : parseDateTime(raw);
    }

    private static LocalDateTime parseDateTime(String raw) {
        String text = raw.trim().replace('T', ' ').replace('/', '-');
        if (text.length() <= 10) {
            try {
                return LocalDate.parse(text).atTime(18, 0);
            } catch (DateTimeParseException e) {
                return null;
            }
        }
        for (DateTimeFormatter f : DATE_TIME_FORMATS) {
            try {
                return LocalDateTime.parse(text, f);
            } catch (DateTimeParseException ignored) {
            }
        }
        return null;
    }

    private static LocalDate requiredDate(Map<String, Object> data, String key) {
        String raw = requiredText(data, key);
        for (DateTimeFormatter f : DATE_FORMATS) {
            try {
                return LocalDate.parse(raw, f);
            } catch (DateTimeParseException ignored) {
            }
        }
        throw new IllegalArgumentException("日期字段 " + key + " 格式无法识别，请用 2027-01-05 这样的格式。");
    }

    private static Long lng(Map<String, Object> data, String key) {
        Object v = data.get(key);
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            return n.longValue();
        }
        try {
            String s = String.valueOf(v).trim();
            return s.isEmpty() ? null : Long.parseLong(s);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("字段 " + key + " 需要是数字。");
        }
    }

    private static Long parseLong(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static BigDecimal dec(Map<String, Object> data, String key) {
        Object v = data.get(key);
        if (v == null || (v instanceof String s && s.isBlank())) {
            return null;
        }
        return new BigDecimal(String.valueOf(v));
    }

    private static Short shortVal(Map<String, Object> data, String key) {
        Object v = data.get(key);
        if (v == null) {
            throw new IllegalArgumentException("缺少必要字段：" + key);
        }
        try {
            return Short.valueOf(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("字段 " + key + " 需要是数字。");
        }
    }

    private static Boolean bool(Map<String, Object> data, String key) {
        Object v = data.get(key);
        if (v == null) {
            return null;
        }
        if (v instanceof Boolean b) {
            return b;
        }
        String s = String.valueOf(v).trim();
        return "true".equalsIgnoreCase(s) || "1".equals(s) || "是".equals(s);
    }

    private static List<String> strList(Map<String, Object> data, String key) {
        Object v = data.get(key);
        if (v == null) {
            return new ArrayList<>();
        }
        List<String> out = new ArrayList<>();
        if (v instanceof Collection<?> c) {
            for (Object o : c) {
                if (o != null && !String.valueOf(o).isBlank()) {
                    out.add(String.valueOf(o).trim());
                }
            }
        } else {
            for (String part : String.valueOf(v).split("[,，\\s]+")) {
                if (!part.isBlank()) {
                    out.add(part.trim());
                }
            }
        }
        return out;
    }

    private static List<Long> longList(Map<String, Object> data, String key) {
        List<Long> out = new ArrayList<>();
        for (String s : strList(data, key)) {
            try {
                out.add(Long.parseLong(s));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("字段 " + key + " 需要是数字编号列表，收到：" + s);
            }
        }
        return out;
    }

}

package com.agri.cms.ai.agent;

import com.agri.cms.ai.tool.AgentTool;
import com.agri.cms.ai.tool.AiSideContext;
import com.agri.cms.ai.tool.ToolResult;
import com.agri.cms.common.utils.LoginScope;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.domain.Settlement;
import com.agri.cms.system.domain.SettlementItem;
import com.agri.cms.system.service.DataScopeService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 月度结算查询工具（A-13，读工具）。
 *
 * 查询指定年月（默认本月）的结算单及明细：机手端查本人，管理端按数据范围汇总。
 * 全部取数回填，不估算。
 *
 * @author agrinav
 */
@Component
public class QuerySettlementTool implements AgentTool {

    private static final String YEAR = "year";
    private static final String MONTH = "month";

    private final ObjectMapper objectMapper;
    private final SettlementQueryService queryService;
    private final DataScopeService dataScopeService;

    public QuerySettlementTool(ObjectMapper objectMapper, SettlementQueryService queryService,
                               DataScopeService dataScopeService) {
        this.objectMapper = objectMapper;
        this.queryService = queryService;
        this.dataScopeService = dataScopeService;
    }

    @Override
    public String name() {
        return "query_settlement";
    }

    @Override
    public String description() {
        return "查询某月（默认本月）的结算单和明细，包含总亩数、总金额。机手端查本人结算；管理端（管理员/公司管理员/财务/队长）自动汇总数据范围内全部机手的结算。当用户问这个月挣了多少、本月结算、我的结算单、本月结算情况时调用。";
    }

    @Override
    public List<String> requiredParams() {
        return List.of();
    }

    @Override
    public JsonNode parametersSchema() {
        ObjectNode schema = objectMapper.createObjectNode();
        schema.put("type", "object");

        ObjectNode properties = objectMapper.createObjectNode();

        ObjectNode year = objectMapper.createObjectNode();
        year.put("type", "integer");
        year.put("description", "年份（可选，默认当前年）");
        properties.set(YEAR, year);

        ObjectNode month = objectMapper.createObjectNode();
        month.put("type", "integer");
        month.put("description", "月份 1-12（可选，默认当前月）");
        properties.set(MONTH, month);

        schema.set("properties", properties);
        return schema;
    }

    @Override
    public boolean isWriteOperation() {
        return false;
    }

    @Override
    public ToolResult execute(Map<String, Object> arguments) {
        String phone = SecurityUtils.getUsername();
        LocalDate now = LocalDate.now();

        Integer year = ToolArgs.toInt(ToolArgs.get(arguments, YEAR));
        Integer month = ToolArgs.toInt(ToolArgs.get(arguments, MONTH));
        int queryYear = year == null ? now.getYear() : year;
        int queryMonth = month == null ? now.getMonthValue() : month;
          if (queryMonth < 1 || queryMonth > 12) {
              return ToolResult.fail("月份取值应为 1-12，请核对。");
          }

          // 管理端：管理员/公司管理员全量、财务全量、队长本片区；机手端只查本人
          LoginScope scope = LoginScope.current();
          boolean appSide = AiSideContext.APP.equals(AiSideContext.get());
          boolean management = !appSide && (scope.isFullScope() || scope.isFinance() || scope.isTeamLeader());
          if (management) {
              return managementSummary(scope, queryYear, queryMonth);
          }

          MonthlySettlementView view = queryService.getMonthlySettlement(phone, queryYear, queryMonth);
        if (view.settlement() == null) {
            return ToolResult.ok(queryYear + "年" + queryMonth + "月暂无您的结算单。");
        }

        Settlement s = view.settlement();
        StringBuilder sb = new StringBuilder();
        sb.append(queryYear).append("年").append(queryMonth).append("月结算单：")
                .append("\n结算单号：").append(s.getSettlementNo())
                .append("\n结算周期：").append(s.getPeriodStart()).append(" 至 ").append(s.getPeriodEnd())
                .append("\n结算状态：").append(settlementStatusText(s.getStatus()))
                .append("\n结算总亩数：").append(s.getTotalArea()).append(" 亩")
                .append("\n结算总金额：").append(s.getTotalAmount()).append(" 元")
                .append("\n明细（共 ").append(view.items().size()).append(" 条）：");

        int i = 1;
        for (SettlementItem item : view.items()) {
            sb.append("\n").append(i++).append(". 作业单 ").append(item.getTrajectoryInfoId())
                    .append("，面积 ").append(item.getArea()).append(" 亩")
                    .append("，单价 ").append(item.getUnitPrice()).append(" 元/亩")
                    .append("，金额 ").append(item.getAmount()).append(" 元");
        }
          return ToolResult.ok(sb.toString());
      }

      /**
       * 管理端结算汇总：全量/财务不按手机号过滤；队长只汇总本片区机手的结算。
       */
      private ToolResult managementSummary(LoginScope scope, int year, int month) {
          List<String> phones = null;
          String scopeText = "全平台";
          if (!scope.isFullScope() && !scope.isFinance()) {
              phones = dataScopeService.listPhonesByDept(scope.getDeptId());
              scopeText = "本片区";
          }
          List<Settlement> rows = queryService.listMonthlySettlements(year, month, phones);
          if (rows.isEmpty()) {
              return ToolResult.ok(year + "年" + month + "月结算单在" + scopeText + "范围内暂无记录；"
                      + "如需核对，可到「内部结算管理」按月份查看是否已生成结算单。");
          }
          BigDecimal totalArea = BigDecimal.ZERO;
          BigDecimal totalAmount = BigDecimal.ZERO;
          Map<String, Integer> statusCounts = new LinkedHashMap<>();
          for (Settlement s : rows) {
              if (s.getTotalArea() != null) totalArea = totalArea.add(s.getTotalArea());
              if (s.getTotalAmount() != null) totalAmount = totalAmount.add(s.getTotalAmount());
              statusCounts.merge(settlementStatusText(s.getStatus()), 1, Integer::sum);
          }
          StringBuilder sb = new StringBuilder();
          sb.append(year).append("年").append(month).append("月结算汇总（管理端，数据范围：").append(scopeText).append("）：\n")
                  .append("结算单数：").append(rows.size()).append(" 份；结算总亩数：").append(totalArea).append(" 亩；结算总金额：").append(totalAmount).append(" 元\n")
                  .append("状态分布：");
          int i = 0;
          for (Map.Entry<String, Integer> e : statusCounts.entrySet()) {
              if (i++ > 0) sb.append("、");
              sb.append(e.getKey()).append(" ").append(e.getValue()).append(" 份");
          }
          sb.append("\n明细（最多展示 20 份）：");
          int shown = 0;
          for (Settlement s : rows) {
              if (++shown > 20) break;
              sb.append("\n").append(shown).append(". 结算单 ").append(s.getSettlementNo())
                      .append("｜机手账号 ").append(s.getPhoneNumber())
                      .append("｜面积 ").append(s.getTotalArea()).append(" 亩")
                      .append("｜金额 ").append(s.getTotalAmount()).append(" 元")
                      .append("｜状态 ").append(settlementStatusText(s.getStatus()))
                      .append("｜周期 ").append(s.getPeriodStart()).append(" 至 ").append(s.getPeriodEnd());
          }
          if (rows.size() > shown) {
              sb.append("\n其余 ").append(rows.size() - shown).append(" 份请在「内部结算管理」按月份查看。");
          }
          sb.append("\n口径：按结算周期开始日期所在月份归集；总金额为结算单 total_amount 之和；管理端按数据范围统计全部机手，机手端仅查本人。");
          return ToolResult.ok(sb.toString());
      }

    private String settlementStatusText(Short status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case 0 -> "已生成";
            case 1 -> "已确认";
            case 2 -> "已付款";
            default -> "未知";
        };
    }
}

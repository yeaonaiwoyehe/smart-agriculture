package com.agri.cms.system.service;

import com.agri.cms.system.domain.Settlement;
import com.agri.cms.system.domain.SettlementItem;
import com.agri.cms.system.domain.vo.SettlementExportVO;

import java.time.LocalDate;
import java.util.List;

/**
 * 结算单 Service（按周期、按机手汇总，支持导出）
 */
public interface SettlementService {

    /**
     * 查询结算单列表
     */
    List<Settlement> selectList(Settlement query);

    /**
     * 机手下拉选项：全部机手（不按片区过滤，财务/管理员需要管理所有机手的结算）。
     * 返回 userId / userName（手机号）/ nickName / phoneNumber。
     */
    List<java.util.Map<String, Object>> listOperatorOptions();

    /**
     * 根据ID查询结算单
     */
    Settlement selectById(Long id);

    /**
     * 查询结算单明细
     */
    List<SettlementItem> selectItems(Long settlementId);

    /**
     * 生成结算单及其明细
     */
    Settlement generate(Short periodType, LocalDate periodStart, LocalDate periodEnd,
                        String phoneNumber, String username);

    /**
     * 补差结算：按当前作业单有效面积重算金额，与已生成结算单的差额生成一张补差单。
     * 不改动已有结算单（含已付款单据）。
     */
    Settlement generateSupplement(Short periodType, LocalDate periodStart, LocalDate periodEnd,
                                  String phoneNumber, String username);

    /**
     * 更新结算单状态（已确认/已付款）
     */
    void updateStatus(Long id, Short status);

    /**
     * 组装导出数据
     */
    List<SettlementExportVO> buildExportData(Long settlementId);
}

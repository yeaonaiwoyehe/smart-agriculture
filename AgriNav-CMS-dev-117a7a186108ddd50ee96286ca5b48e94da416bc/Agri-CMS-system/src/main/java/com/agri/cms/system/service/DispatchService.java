package com.agri.cms.system.service;

import com.agri.cms.common.enums.UserStatus;
import com.agri.cms.ai.agent.AgentTaskClaim;
import com.agri.cms.ai.agent.TaskQueryService;
import com.agri.cms.ai.agent.mapper.AgentTaskClaimMapper;
import com.agri.cms.common.core.domain.entity.SysUser;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.common.utils.LoginScope;
import com.agri.cms.common.utils.SecurityUtils;
import com.agri.cms.system.domain.AgriculturalMachinery;
import com.agri.cms.system.domain.FarmWork;
import com.agri.cms.system.domain.FarmWorkLandPlot;
import com.agri.cms.system.domain.FarmWorkType;
import com.agri.cms.system.domain.FieldWork;
import com.agri.cms.system.domain.WorkDispatch;
import com.agri.cms.system.domain.dto.BatchDispatchRequest;
import com.agri.cms.system.domain.dto.DispatchRequest;
import com.agri.cms.system.mapper.FarmWorkInfoMapper;
import com.agri.cms.system.mapper.FarmWorkLandPlotMapper;
import com.agri.cms.system.mapper.FarmWorkTypeMapper;
import com.agri.cms.system.mapper.FieldWorkMapper;
import com.agri.cms.system.mapper.SysUserMapper;
import com.agri.cms.system.mapper.WorkDispatchMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 作业调度派单服务（A-19，MP-02）。
 *
 * 提供单选/批量派单、指定机手与时限、接单/完成/取消的状态流转，以及超时
 * 标记与完成率统计。派单为管理员操作；机手仅能对派给自己的单接单、完成。
 *
 * @author agrinav
 */
@Service
public class DispatchService {

    private static final Logger log = LoggerFactory.getLogger(DispatchService.class);

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.BASIC_ISO_DATE;

    /** 未结束、可被纳入超时判断的状态 */
    private static final List<String> OPEN_STATUSES =
            List.of(WorkDispatch.STATUS_DISPATCHED, WorkDispatch.STATUS_ACCEPTED);

    private final WorkDispatchMapper dispatchMapper;
    private final FarmWorkInfoMapper farmWorkMapper;
    private final FarmWorkLandPlotMapper workLandPlotMapper;
    private final SysUserMapper sysUserMapper;
    private final DataScopeService dataScopeService;
    /** 认领记录：派单时同步写入，把任务锁定给被派机手，防止 App 端被他人认领 */
    private final AgentTaskClaimMapper claimMapper;
    /** 农机档案：派单指定具体设备时校验并取名称 */
    private final AgriculturalMachineryInfoService machineInfoService;
    /** 农活-作业类型关联：派单时把作业类型落到派单上，列表/结算才有依据 */
    private final FarmWorkTypeMapper farmWorkTypeMapper;
    /** 作业类型字典：把 work_type 编码翻译成中文名称 */
    private final FieldWorkMapper fieldWorkMapper;
    /** 单机派单串行锁：农机占用/农活重复是“先查后写”，用锁避免同实例并发派单穿透；多实例需换成 DB 锁/唯一约束 */
    private final ReentrantLock dispatchLock = new ReentrantLock();
    /** 单条派单事务模板：把“写派单 + 锁定农活认领”放在同一事务，失败回滚 */
    private final TransactionTemplate transactionTemplate;

    public DispatchService(WorkDispatchMapper dispatchMapper,
                           FarmWorkInfoMapper farmWorkMapper,
                           FarmWorkLandPlotMapper workLandPlotMapper,
                           SysUserMapper sysUserMapper,
                           DataScopeService dataScopeService,
                           AgentTaskClaimMapper claimMapper,
                           AgriculturalMachineryInfoService machineInfoService,
                           FarmWorkTypeMapper farmWorkTypeMapper,
                           FieldWorkMapper fieldWorkMapper,
                           PlatformTransactionManager transactionManager) {
        this.dispatchMapper = dispatchMapper;
        this.farmWorkMapper = farmWorkMapper;
        this.workLandPlotMapper = workLandPlotMapper;
        this.sysUserMapper = sysUserMapper;
        this.dataScopeService = dataScopeService;
        this.claimMapper = claimMapper;
        this.machineInfoService = machineInfoService;
        this.farmWorkTypeMapper = farmWorkTypeMapper;
        this.fieldWorkMapper = fieldWorkMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * 单选派单。
     */
    public WorkDispatch dispatchOne(DispatchRequest request, String operatorId) {
        if (request == null) {
            throw new ServiceException("派单参数不能为空");
        }
        if (request.getAssigneeId() == null) {
            throw new ServiceException("派单需要指定机手");
        }
        if (request.getFarmWorkId() == null || request.getFarmWorkId().isBlank()) {
            throw new ServiceException("派单需要指定农活");
        }
        dispatchLock.lock();
        try {
            // 单条派单整体放在一个事务里：写派单 + 锁定认领要么都成功、要么都回滚
            return transactionTemplate.execute(status ->
                    doDispatch(request.getFarmWorkId(), request.getAssigneeId(),
                            request.getDeadline(), request.getRemark(), request.getUnitPrice(),
                            request.getMachineId(), operatorId, false));
        } finally {
            dispatchLock.unlock();
        }
    }

    /**
     * 批量派单：多个农活派给同一机手，统一时限。
     */
    public List<WorkDispatch> dispatchBatch(BatchDispatchRequest request, String operatorId) {
        if (request == null || request.getFarmWorkIds() == null || request.getFarmWorkIds().isEmpty()) {
            throw new ServiceException("请至少选择一个农活进行批量派单");
        }
          if (request.getAssigneeId() == null) {
              throw new ServiceException("批量派单需要指定机手");
          }
          dispatchLock.lock();
          try {
              // 批量派单同一台农机绑定本批全部任务；先校验农机可用且未被其他派单占用，避免批内自锁
              AgriculturalMachinery batchMachine = requireUsableMachine(request.getMachineId(), false);

              List<WorkDispatch> result = new ArrayList<>();
              List<String> failed = new ArrayList<>();
              for (String farmWorkId : request.getFarmWorkIds()) {
                  try {
                      // 每条任务独立事务：失败只回滚该条，不留下半条派单/半条认领；整批仍保持“部分成功可核对”的既有语义
                      WorkDispatch created = transactionTemplate.execute(status ->
                              doDispatch(farmWorkId, request.getAssigneeId(),
                                      request.getDeadline(), request.getRemark(), null,
                                      batchMachine.getId(), operatorId, true));
                      if (created != null) result.add(created);
                  } catch (ServiceException e) {
                      // 批量中个别农活失败不影响其余，收集后统一提示
                      failed.add(farmWorkId + "（" + e.getMessage() + "）");
                  }
              }
              if (!failed.isEmpty()) {
                  log.warn("[A-19] 批量派单部分失败：{}", failed);
                  throw new ServiceException("以下农活派单失败：" + String.join("；", failed));
              }
              return result;
          } finally {
              dispatchLock.unlock();
          }
    }

    /**
     * 派单核心逻辑：校验农活、机手，防重复，落库。
     */
      private WorkDispatch doDispatch(String farmWorkId, Long assigneeId,
                                      LocalDateTime deadline, String remark,
                                      java.math.BigDecimal unitPrice, String machineId, String operatorId,
                                      boolean skipMachineOccupancyCheck) {
        // 校验农活存在且未结束
        FarmWork work = farmWorkMapper.selectById(farmWorkId);
        if (work == null) {
            throw new ServiceException("农活 " + farmWorkId + " 不存在");
        }
        if (work.getStatus() != null && work.getStatus() == 1) {
            throw new ServiceException("农活 " + farmWorkId + " 已下架，无法派单");
        }
        // 3 = 已完成：已完成的活不能再派一次，否则会重开作业、重复计面积
        if (work.getStatus() != null && work.getStatus() == 3) {
            throw new ServiceException("农活「" + work.getName() + "」已完成，不能重复派单");
        }
        if (work.getStatus() != null && work.getStatus() == 4) {
            throw new ServiceException("农活「" + work.getName() + "」已截止，请先延长截止时间再派单");
        }
        // 已过截止时间的任务不允许再派单：即使定时任务还没把它置为已下架，
        // 也不能把过期作业派给机手（否则派出去就是注定超时）
        if (work.getEndTime() != null && work.getEndTime().isBefore(LocalDateTime.now())) {
            throw new ServiceException("农活「" + work.getName() + "」已过截止时间（"
                    + work.getEndTime() + "），请先延长截止时间再派单");
        }

        // 防重复：同一农活已有未结束的派单
        Long activeCount = dispatchMapper.selectCount(
                new LambdaQueryWrapper<WorkDispatch>()
                        .eq(WorkDispatch::getFarmWorkId, farmWorkId)
                        .in(WorkDispatch::getStatus, OPEN_STATUSES));
        if (activeCount != null && activeCount > 0) {
            throw new ServiceException("农活 " + farmWorkId + " 已有进行中的派单，请勿重复派单");
        }

        // 防重复：任务已被机手认领（含进行中）时不允许再派单
        AgentTaskClaim claimed = claimMapper.selectOne(new LambdaQueryWrapper<AgentTaskClaim>()
                .eq(AgentTaskClaim::getFarmWorkId, farmWorkId)
                .eq(AgentTaskClaim::getStatus, "CLAIMED")
                .last("limit 1"));
        if (claimed != null) {
            String who = claimed.getNickName() != null && !claimed.getNickName().isBlank()
                    ? claimed.getNickName() : claimed.getUserName();
            throw new ServiceException("农活「" + work.getName() + "」已被机手「" + who + "」认领或正在作业，不能重复派单");
        }

        // 与账号启停使用同一行锁，确保写入新派单时账号仍可接单。
        SysUser assignee = sysUserMapper.selectAssigneeForUpdate(assigneeId);
        if (assignee == null) {
            throw new ServiceException("机手 " + assigneeId + " 不存在");
        }
        if (UserStatus.DISABLE.getCode().equals(assignee.getStatus())) {
            throw new ServiceException("该机手已停用，请选择其他机手");
        }

        // 队长只能向本片区机手派单；admin/company_admin 不受限
        LoginScope scope = LoginScope.current();
        if (scope.isTeamLeader()
                && (assignee.getDeptId() == null || !assignee.getDeptId().equals(scope.getDeptId()))) {
            throw new ServiceException("只能向本片区的机手派单");
        }

        // 农活关联地块（地图定位用）
        FarmWorkLandPlot rel = workLandPlotMapper.selectOne(
                new LambdaQueryWrapper<FarmWorkLandPlot>()
                        .eq(FarmWorkLandPlot::getFarmWorkId, farmWorkId)
                        .last("limit 1"));
        Long plotId = rel == null ? null : rel.getLandPlotId();

        LocalDateTime now = LocalDateTime.now();
        WorkDispatch dispatch = new WorkDispatch();
        dispatch.setId(IdWorker.getId());
        dispatch.setDispatchNo(nextDispatchNo());
        dispatch.setFarmWorkId(farmWorkId);
        dispatch.setFarmWorkName(work.getName());
        dispatch.setPlotId(plotId);
        dispatch.setAssigneeId(String.valueOf(assigneeId));
        dispatch.setAssigneeName(assignee.getUserName());
        dispatch.setAssigneeNick(assignee.getNickName());
        dispatch.setDeadline(deadline);
        // 取消「接收」环节：派单即生效（管理员/队长可取消派单），直接进入 ACCEPTED，
        // 机手端不再需要点「接收任务」；acceptTime 记为派单时间，历史统计/超时逻辑不受影响。
        dispatch.setStatus(WorkDispatch.STATUS_ACCEPTED);
        dispatch.setDispatchBy(operatorId);
        dispatch.setDispatchTime(now);
        dispatch.setAcceptTime(now);
        dispatch.setRemark(remark);
        dispatch.setUnitPrice(unitPrice);
        // 作业类型：从农活关联的 farm_work_type 取，落到派单上
        // （历史缺陷：doDispatch 从不写 work_type，导致调度列表作业类型恒为空、结算也无法按类型定价）
        FarmWorkType workTypeRel = farmWorkTypeMapper.selectOne(
                new LambdaQueryWrapper<FarmWorkType>()
                        .eq(FarmWorkType::getFarmWorkId, farmWorkId)
                        .last("limit 1"));
        if (workTypeRel != null && workTypeRel.getWorkTypeId() != null) {
            dispatch.setWorkType(String.valueOf(workTypeRel.getWorkTypeId()));
            FieldWork workType = fieldWorkMapper.selectById(workTypeRel.getWorkTypeId());
            if (workType != null) {
                dispatch.setWorkTypeName(workType.getWorkName());
            }
        }
          // 指定农机：同一机手可能有多台车，必须落到具体设备，结算/统计才有依据
          AgriculturalMachinery machine = requireUsableMachine(machineId, skipMachineOccupancyCheck);
          // 片区规则：机手只能使用其所在片区的农机（管理员可以看全部，但选择时同样受此约束）
          if (machine.getDeptId() != null && assignee.getDeptId() != null
                  && !machine.getDeptId().equals(assignee.getDeptId())) {
              throw new ServiceException("农机「" + machine.getName() + "」属于其他片区，"
                      + "机手「" + assignee.getNickName() + "」只能使用本片区农机");
          }
          dispatch.setMachineId(machine.getId());
          dispatch.setMachineName(machine.getName());
          dispatchMapper.insert(dispatch);
        // 派单即锁定任务：写一条认领记录，App 端其他机手再认领会提示"已被认领"
        lockTaskToAssignee(farmWorkId, assignee, dispatch.getDispatchNo());

        log.info("[A-19] 派单成功：{} 农活={} 机手={} 时限={}",
                dispatch.getDispatchNo(), farmWorkId, assigneeId, deadline);
          return dispatch;
      }

      /**
       * 校验派单农机：必须指定、必须存在且处于上架状态（status=0）；默认还要未被任何未结束派单占用。
       * 批量派单在批前用 skipOccupancy=false 校验一次，批内复用同一农机时传 true，避免批内自锁。
       */
      private AgriculturalMachinery requireUsableMachine(String machineId, boolean skipOccupancy) {
          if (machineId == null || machineId.isBlank()) {
              throw new ServiceException("派单必须指定农机（哪台车干活），请选择具体作业设备");
          }
          AgriculturalMachinery machine = machineInfoService.getById(machineId);
          if (machine == null) {
              throw new ServiceException("农机 " + machineId + " 不存在，请刷新后重新选择");
          }
          if (machine.getStatus() == null || machine.getStatus() != 0) {
              throw new ServiceException("农机「" + machine.getName() + "」已下架或已注销，不能派单");
          }
          if (!skipOccupancy) {
              WorkDispatch occupied = dispatchMapper.selectOne(new LambdaQueryWrapper<WorkDispatch>()
                      .eq(WorkDispatch::getMachineId, machineId)
                      .in(WorkDispatch::getStatus, OPEN_STATUSES)
                      // 已过截止时间的单不再视为占用（定时任务会将其置为 TIMEOUT 并释放认领）
                      .and(w -> w.isNull(WorkDispatch::getDeadline).or().gt(WorkDispatch::getDeadline, LocalDateTime.now()))
                      .orderByDesc(WorkDispatch::getDispatchTime)
                      .last("limit 1"));
              if (occupied != null) {
                  String who = occupied.getAssigneeNick() != null && !occupied.getAssigneeNick().isBlank()
                          ? occupied.getAssigneeNick() : occupied.getAssigneeName();
                  throw new ServiceException("农机「" + machine.getName() + "」已被派单「"
                          + occupied.getDispatchNo() + "」占用"
                          + (who != null && !who.isBlank() ? "（机手 " + who + "）" : "")
                          + "，请先完成/取消该派单或选择其他农机");
              }
          }
          return machine;
      }

      /**
       * 派单可选农机：仅上架农机，并标记当前是否被未结束派单占用（前端禁用占用项）。
       */
      public List<Map<String, Object>> machineOptions(Long assigneeId) {
          // 先刷新超时：避免超期派单继续把农机标成“占用”
          markTimeout();
          // 片区规则：指定了机手时，只能选该机手所在片区的农机
          Long assigneeDeptId = null;
          if (assigneeId != null) {
              SysUser assignee = sysUserMapper.selectUserById(assigneeId);
              if (assignee != null) {
                  assigneeDeptId = assignee.getDeptId();
              }
          }
          LambdaQueryWrapper<AgriculturalMachinery> wrapper = new LambdaQueryWrapper<AgriculturalMachinery>()
                  .eq(AgriculturalMachinery::getStatus, 0);
          if (assigneeDeptId != null) {
              wrapper.eq(AgriculturalMachinery::getDeptId, assigneeDeptId);
          } else if (LoginScope.current().isTeamLeader()) {
              wrapper.eq(AgriculturalMachinery::getDeptId, LoginScope.current().getDeptId());
          }
          wrapper.orderByAsc(AgriculturalMachinery::getName);
          List<AgriculturalMachinery> machines = machineInfoService.list(wrapper);
          List<WorkDispatch> open = dispatchMapper.selectList(new LambdaQueryWrapper<WorkDispatch>()
                  .in(WorkDispatch::getStatus, OPEN_STATUSES)
                  .and(w -> w.isNull(WorkDispatch::getDeadline).or().gt(WorkDispatch::getDeadline, LocalDateTime.now()))
                  .isNotNull(WorkDispatch::getMachineId)
                  .ne(WorkDispatch::getMachineId, ""));
          Map<String, WorkDispatch> busy = new LinkedHashMap<>();
          for (WorkDispatch d : open) {
              if (d.getMachineId() != null && !d.getMachineId().isBlank()) {
                  busy.putIfAbsent(d.getMachineId(), d);
              }
          }
          List<Map<String, Object>> options = new ArrayList<>();
          for (AgriculturalMachinery m : machines) {
              Map<String, Object> row = new LinkedHashMap<>();
              row.put("id", m.getId());
              row.put("name", m.getName());
              row.put("typeId", m.getTypeId());
              WorkDispatch d = busy.get(m.getId());
              row.put("occupied", d != null);
              if (d != null) {
                  row.put("dispatchNo", d.getDispatchNo());
                  row.put("assigneeNick", d.getAssigneeNick() != null && !d.getAssigneeNick().isBlank()
                          ? d.getAssigneeNick() : d.getAssigneeName());
                  row.put("deadline", d.getDeadline() == null ? null : d.getDeadline().toString());
              }
              options.add(row);
          }
          return options;
      }

    /**
     * 机手接单：仅被派机手本人可操作，待接单 -> 进行中。
     */
    public void accept(Long id, String userId) {
        WorkDispatch dispatch = mustGet(id);
        if (!WorkDispatch.STATUS_DISPATCHED.equals(dispatch.getStatus())) {
            throw new ServiceException("当前派单状态为「" + statusText(dispatch.getStatus()) + "」，无法接单");
        }
        if (!dispatch.getAssigneeId().equals(userId)) {
            throw new ServiceException("该派单不属于您，无法接单");
        }
        dispatch.setStatus(WorkDispatch.STATUS_ACCEPTED);
        dispatch.setAcceptTime(LocalDateTime.now());
        dispatchMapper.updateById(dispatch);
    }

    /**
     * 完成派单：仅被派机手本人可操作，进行中 -> 已完成。
     */
    public void complete(Long id, String userId) {
        WorkDispatch dispatch = mustGet(id);
        if (!WorkDispatch.STATUS_ACCEPTED.equals(dispatch.getStatus())) {
            throw new ServiceException("只有进行中的派单才能标记完成，当前状态为「"
                    + statusText(dispatch.getStatus()) + "」");
        }
        if (!dispatch.getAssigneeId().equals(userId)) {
            throw new ServiceException("该派单不属于您，无法操作");
        }
        dispatch.setStatus(WorkDispatch.STATUS_COMPLETED);
        dispatch.setCompleteTime(LocalDateTime.now());
        dispatchMapper.updateById(dispatch);
    }

    /**
     * 取消派单（管理员），已完成的不可取消；队长只能取消本片区派单。
     */
    public void cancel(Long id, String operatorId) {
        WorkDispatch dispatch = mustGet(id);
        assertCanManage(dispatch);
        if (WorkDispatch.STATUS_COMPLETED.equals(dispatch.getStatus())) {
            throw new ServiceException("已完成的派单无法取消");
        }
        if (WorkDispatch.STATUS_CANCELLED.equals(dispatch.getStatus())) {
            throw new ServiceException("该派单已取消，无需重复操作");
        }
        dispatch.setStatus(WorkDispatch.STATUS_CANCELLED);
        dispatchMapper.updateById(dispatch);
        // 取消派单同时释放任务锁定，任务回到可认领状态
        releaseTaskClaim(dispatch);
        log.info("[A-19] 管理员 {} 取消派单 {}", operatorId, dispatch.getDispatchNo());
    }

    /**
     * 超时标记：把所有未完成且已过时限的派单更新为 TIMEOUT，返回处理条数。
     */
    public int markTimeout() {
        String operator = currentOperator();
        List<WorkDispatch> overdue = dispatchMapper.selectList(
                new LambdaQueryWrapper<WorkDispatch>()
                        .in(WorkDispatch::getStatus, OPEN_STATUSES)
                        .isNotNull(WorkDispatch::getDeadline)
                        .lt(WorkDispatch::getDeadline, LocalDateTime.now()));
        for (WorkDispatch dispatch : overdue) {
            String previousStatus = dispatch.getStatus();
            // 仅命中仍处于开放状态的单并更新为 TIMEOUT；已超时单不在 OPEN_STATUSES，重复执行不会重复处理，天然幂等。
            dispatch.setStatus(WorkDispatch.STATUS_TIMEOUT);
            dispatchMapper.updateById(dispatch);
            // 超时同样释放任务锁定，避免任务被超时单长期占住
            releaseTaskClaim(dispatch);
            log.info("[A-19] 超时状态变更：派单={} {}->{} 操作人={}",
                    dispatch.getId(), previousStatus, WorkDispatch.STATUS_TIMEOUT, operator);
        }
        if (!overdue.isEmpty()) {
            log.info("[A-19] 标记超时派单 {} 条，操作人={}", overdue.size(), operator);
        }
        return overdue.size();
    }

    /**
     * 定时超时检查：派单超时不能只靠“有人打开页面”才触发，否则超期单会长期占用农机。
     * 每 1 分钟刷新一次；currentOperator() 对无安全上下文返回 system/scheduled。
     */
    @Scheduled(cron = "0 */1 * * * ?", zone = "Asia/Shanghai")
    public void autoMarkTimeout() {
        try {
            int count = markTimeout();
            if (count > 0) {
                log.info("[A-19] 定时超时检查：标记超时派单 {} 条", count);
            }
        } catch (Exception e) {
            log.warn("[A-19] 定时超时检查失败：{}", e.getMessage());
        }
    }

    /**
     * 列表查询（只读，不再触发超时刷新）：按状态/机手/农活筛选，按派单时间倒序。
     */
    public List<WorkDispatch> selectList(WorkDispatch query) {
        LambdaQueryWrapper<WorkDispatch> wrapper = new LambdaQueryWrapper<>();
        if (query != null) {
            if (query.getStatus() != null && !query.getStatus().isBlank()) {
                wrapper.eq(WorkDispatch::getStatus, query.getStatus());
            }
            if (query.getAssigneeId() != null && !query.getAssigneeId().isBlank()) {
                wrapper.eq(WorkDispatch::getAssigneeId, query.getAssigneeId());
            }
            if (query.getFarmWorkId() != null && !query.getFarmWorkId().isBlank()) {
                wrapper.eq(WorkDispatch::getFarmWorkId, query.getFarmWorkId());
            }
        }
        applyDataScope(wrapper);
        wrapper.orderByDesc(WorkDispatch::getDispatchTime);
        List<WorkDispatch> rows = dispatchMapper.selectList(wrapper);
        fillWorkTypeNames(rows);
        return rows;
    }

    /**
     * 补作业类型名称：work_type 存的是 4001-4006 编码，列表要显示中文名。
     * 历史派单（本次修复前落库）work_type 可能为空，此时名称留空由前端显示"—"。
     */
    private void fillWorkTypeNames(List<WorkDispatch> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        java.util.Set<Long> ids = new java.util.HashSet<>();
        for (WorkDispatch row : rows) {
            String code = row.getWorkType();
            if (code != null && !code.isBlank()) {
                try {
                    ids.add(Long.valueOf(code.trim()));
                } catch (NumberFormatException ignored) {
                    // work_type 非数字编码时按原始值展示，不猜测名称
                }
            }
        }
        Map<Long, String> nameMap = new LinkedHashMap<>();
        if (!ids.isEmpty()) {
            for (FieldWork work : fieldWorkMapper.selectBatchIds(ids)) {
                nameMap.put(work.getId(), work.getWorkName());
            }
        }
        for (WorkDispatch row : rows) {
            String code = row.getWorkType();
            if (code != null && !code.isBlank()) {
                try {
                    row.setWorkTypeName(nameMap.get(Long.valueOf(code.trim())));
                } catch (NumberFormatException ignored) {
                    row.setWorkTypeName(null);
                }
            }
        }
    }

    /**
     * 数据范围：全量角色（admin/company_admin）不加条件；队长限本片区机手；
     * 其余角色（含 finance、机手）仅本人，finance 不会仅凭角色获得派单全量。
     */
    private void applyDataScope(LambdaQueryWrapper<WorkDispatch> wrapper) {
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope()) {
            return;
        }
        if (scope.isTeamLeader()) {
            List<String> assigneeIds = dataScopeService.listUserIdsByDept(scope.getDeptId());
            if (assigneeIds.isEmpty()) {
                wrapper.eq(WorkDispatch::getAssigneeId, "-1");
            } else {
                wrapper.in(WorkDispatch::getAssigneeId, assigneeIds);
            }
        } else {
            wrapper.eq(WorkDispatch::getAssigneeId, String.valueOf(scope.getUserId()));
        }
    }

    /**
     * 详情查询：取出记录后校验当前登录者的数据所有权，防止凭 ID 越权读取。
     */
    public WorkDispatch selectById(Long id) {
        WorkDispatch dispatch = mustGet(id);
        assertCanAccess(dispatch);
        fillWorkTypeNames(List.of(dispatch));
        return dispatch;
    }

    /**
     * 完成率统计（只读，按当前角色数据范围）：总数、各状态数量、完成率与超时率。
     */
    public Map<String, Object> completionStats() {
        LambdaQueryWrapper<WorkDispatch> scopeWrapper = new LambdaQueryWrapper<>();
        applyDataScope(scopeWrapper);
        List<WorkDispatch> all = dispatchMapper.selectList(scopeWrapper);

        int total = all.size();
        long completed = countByStatus(all, WorkDispatch.STATUS_COMPLETED);
        long timeout = countByStatus(all, WorkDispatch.STATUS_TIMEOUT);
        long accepted = countByStatus(all, WorkDispatch.STATUS_ACCEPTED);
        long dispatched = countByStatus(all, WorkDispatch.STATUS_DISPATCHED);
        long cancelled = countByStatus(all, WorkDispatch.STATUS_CANCELLED);

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("total", total);
        stats.put("completed", completed);
        stats.put("accepted", accepted);
        stats.put("dispatched", dispatched);
        stats.put("timeout", timeout);
        stats.put("cancelled", cancelled);
        // 完成率按全部派单计，无单时为 0
        stats.put("completionRate", total == 0 ? 0 : Math.round(completed * 10000.0 / total) / 100.0);
        stats.put("timeoutRate", total == 0 ? 0 : Math.round(timeout * 10000.0 / total) / 100.0);
        return stats;
    }

    private long countByStatus(List<WorkDispatch> all, String status) {
        return all.stream().filter(d -> status.equals(d.getStatus())).count();
    }

    private WorkDispatch mustGet(Long id) {
        if (id == null) {
            throw new ServiceException("派单 ID 不能为空");
        }
        WorkDispatch dispatch = dispatchMapper.selectById(id);
        if (dispatch == null) {
            throw new ServiceException("未找到派单记录 " + id);
        }
        return dispatch;
    }

    /**
     * 读取所有权：全量角色放行；队长限本片区执行人；其余角色（含 finance、机手）仅本人。
     */
    private void assertCanAccess(WorkDispatch dispatch) {
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope()) {
            return;
        }
        if (scope.isTeamLeader()) {
            if (!dataScopeService.listUserIdsByDept(scope.getDeptId()).contains(dispatch.getAssigneeId())) {
                throw new ServiceException("无权访问其他片区的派单", 403);
            }
            return;
        }
        if (!dispatch.getAssigneeId().equals(String.valueOf(scope.getUserId()))) {
            throw new ServiceException("无权访问该派单", 403);
        }
    }

    /**
     * 管理操作所有权（取消等）：仅全量角色或本片区队长；其他角色一律拒绝。
     */
    private void assertCanManage(WorkDispatch dispatch) {
        LoginScope scope = LoginScope.current();
        if (scope.isFullScope()) {
            return;
        }
        if (scope.isTeamLeader()) {
            if (!dataScopeService.listUserIdsByDept(scope.getDeptId()).contains(dispatch.getAssigneeId())) {
                throw new ServiceException("只能管理本片区的派单", 403);
            }
            return;
        }
        throw new ServiceException("无权管理该派单", 403);
    }

    /**
     * 读取当前操作人名称用于审计；无安全上下文（如定时任务）时返回系统标识。
     */
    private String currentOperator() {
        try {
            return SecurityUtils.getUsername();
        } catch (Exception e) {
            return "system/scheduled";
        }
    }

    private String nextDispatchNo() {
        String date = LocalDate.now().format(DATE_FMT);
        String random = UUID.randomUUID().toString().replace("-", "")
                .substring(0, 4).toUpperCase();
        return "DP-" + date + "-" + random;
    }

    private String statusText(String status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case WorkDispatch.STATUS_DISPATCHED -> "待接单";
            case WorkDispatch.STATUS_ACCEPTED -> "进行中";
            case WorkDispatch.STATUS_COMPLETED -> "已完成";
            case WorkDispatch.STATUS_TIMEOUT -> "已超时";
            case WorkDispatch.STATUS_CANCELLED -> "已取消";
            default -> status;
        };
    }

    /**
     * 派单时把任务锁定给被派机手：写一条 CLAIMED 认领记录。
     *
     * 认领与派单原来是两套互不感知的机制（agent_task_claim / work_dispatch），
     * 会出现"派给了张三、李四却还能在 App 认领"的冲突。这里以认领记录作为唯一锁，
     * 已存在认领记录时直接跳过（幂等）。
     */
    private void lockTaskToAssignee(String farmWorkId, SysUser assignee, String dispatchNo) {
        Long claimed = claimMapper.selectCount(new LambdaQueryWrapper<AgentTaskClaim>()
                .eq(AgentTaskClaim::getFarmWorkId, farmWorkId)
                .eq(AgentTaskClaim::getStatus, TaskQueryService.ClaimStatus.CLAIMED.code()));
        if (claimed != null && claimed > 0) {
            return;
        }
        AgentTaskClaim claim = new AgentTaskClaim();
        claim.setFarmWorkId(farmWorkId);
        claim.setUserId(String.valueOf(assignee.getUserId()));
        claim.setUserName(assignee.getUserName());
        claim.setNickName(assignee.getNickName());
        // 派单号同时作为认领回执号，便于两个页面对账
        claim.setReceiptNo(dispatchNo);
        claim.setStatus(TaskQueryService.ClaimStatus.CLAIMED.code());
        claim.setCreateTime(LocalDateTime.now());
        claimMapper.insert(claim);
        log.info("[A-19] 派单锁定任务：农活={} 机手={} 回执={}", farmWorkId, assignee.getUserId(), dispatchNo);
    }

    /**
     * 取消/超时派单时释放任务锁定，让任务重新回到可认领状态。
     */
    private void releaseTaskClaim(WorkDispatch dispatch) {
        if (dispatch.getFarmWorkId() == null || dispatch.getAssigneeId() == null) {
            return;
        }
        claimMapper.delete(new LambdaQueryWrapper<AgentTaskClaim>()
                .eq(AgentTaskClaim::getFarmWorkId, dispatch.getFarmWorkId())
                .eq(AgentTaskClaim::getUserId, dispatch.getAssigneeId())
                .eq(AgentTaskClaim::getStatus, TaskQueryService.ClaimStatus.CLAIMED.code()));
    }
}

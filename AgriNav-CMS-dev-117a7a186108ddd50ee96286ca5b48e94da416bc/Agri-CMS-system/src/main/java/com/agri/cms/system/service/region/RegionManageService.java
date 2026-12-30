package com.agri.cms.system.service.region;

import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.system.domain.vo.LandRegionRow;
import com.agri.cms.system.domain.vo.TeamLeaderOption;
import com.agri.cms.system.mapper.RegionManageMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * 片区管理（统一到部门口径）：片区 = 田野通下的二级部门。
 * 新增/修改/删除片区，以及把地块批量调整到指定片区。
 * 与账号 dept_id、地块 dept_id、队长数据权限共用同一套数据。
 */
@Service
public class RegionManageService {

    private final RegionManageMapper mapper;

    public RegionManageService(RegionManageMapper mapper) {
        this.mapper = mapper;
    }

      public List<LandRegionRow> list() {
          return mapper.listRegions();
      }

      /** 负责人下拉：仅队长角色账号；电话随账号带出。 */
      public List<TeamLeaderOption> listTeamLeaders() {
          return mapper.listTeamLeaders();
      }

    @Transactional(rollbackFor = Exception.class)
    public void create(String deptName, String leader, String phone, Integer orderNum, String status, Long operatorId) {
        String name = normalizeName(deptName);
        String leaderText = trimToEmpty(leader);
        String phoneText = trimToEmpty(phone);
          validateText(leaderText, 30, "负责人");
          validateText(phoneText, 20, "联系电话");
          validateLeader(leaderText, phoneText, null, null);
        String statusValue = normalizeStatus(status);
        if (mapper.countRegionName(name, null) > 0) {
            throw new ServiceException("片区名称已存在：" + name);
        }
        Long deptId = mapper.nextDeptId();
        mapper.insertRegion(deptId, name, orderNum == null ? 0 : orderNum, leaderText, phoneText,
                statusValue, String.valueOf(operatorId));
    }

    @Transactional(rollbackFor = Exception.class)
      public void update(Long deptId, String deptName, String leader, String phone, Integer orderNum, String status, Long operatorId) {
          LandRegionRow current = deptId == null ? null : mapper.selectRegion(deptId);
          if (current == null) {
              throw new ServiceException("片区不存在或已删除");
          }
        String name = normalizeName(deptName);
        String leaderText = trimToEmpty(leader);
        String phoneText = trimToEmpty(phone);
          validateText(leaderText, 30, "负责人");
          validateText(phoneText, 20, "联系电话");
          validateLeader(leaderText, phoneText, current.getLeader(), current.getPhone());
        String statusValue = normalizeStatus(status);
        if (mapper.countRegionName(name, deptId) > 0) {
            throw new ServiceException("片区名称已存在：" + name);
        }
        mapper.updateRegion(deptId, name, orderNum == null ? 0 : orderNum, leaderText, phoneText,
                statusValue, String.valueOf(operatorId));
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(Long deptId) {
        if (deptId == null || mapper.selectRegion(deptId) == null) {
            throw new ServiceException("片区不存在或已删除");
        }
        if (mapper.countChildRegions(deptId) > 0) {
            throw new ServiceException("该片区下还有下级部门，不能删除");
        }
        long plotCount = mapper.countRegionPlots(deptId);
        if (plotCount > 0) {
            throw new ServiceException("该片区下还有 " + plotCount + " 块地块，请先在地块台账中把地块调整到其他片区后再删除");
        }
        long userCount = mapper.countRegionUsers(deptId);
        if (userCount > 0) {
            throw new ServiceException("该片区下还有 " + userCount + " 个账号，请先在权限与审计中把账号调整到其他片区后再删除");
        }
        mapper.deleteRegion(deptId);
    }

    /** 把一批地块调整到指定片区；要求地块全部存在且未删除，整批成功或整批失败 */
    @Transactional(rollbackFor = Exception.class)
    public int assignPlots(Long deptId, List<String> plotIds, Long operatorId) {
        if (deptId == null || mapper.selectRegion(deptId) == null) {
            throw new ServiceException("目标片区不存在或已删除");
        }
        List<Long> ids = parsePlotIds(plotIds);
        List<Long> existing = mapper.existingPlotIds(ids);
        if (existing == null || new HashSet<>(existing).size() != ids.size()) {
            throw new ServiceException("部分地块不存在、已删除或编号无效，本次调整未生效");
        }
        return mapper.assignPlots(ids, deptId, String.valueOf(operatorId));
    }

    private static String normalizeName(String value) {
        String name = trimToEmpty(value);
        if (name.isEmpty()) {
            throw new ServiceException("请填写片区名称");
        }
        validateText(name, 30, "片区名称");
        return name;
    }

    /**
     * 负责人/电话只能来自 team_leader 角色账号（电话随账号自动带出）；
     * 兼容历史数据：编辑时若原负责人/电话未改动，允许保留旧值以便平滑迁移。
     */
    private void validateLeader(String leader, String phone, String currentLeader, String currentPhone) {
        if (leader == null || leader.isEmpty()) {
            if (phone != null && !phone.isEmpty()) {
                throw new ServiceException("请先选择负责人，联系电话会随队长账号自动带出");
            }
            return;
        }
        if (phone == null || phone.isEmpty()) {
            throw new ServiceException("所选队长账号未填写手机号，请先在账号管理中补充联系电话");
        }
        if (mapper.countTeamLeader(leader, phone) > 0) {
            return;
        }
        boolean legacyUnchanged = currentLeader != null && leader.equals(currentLeader)
                && phone.equals(currentPhone == null ? "" : currentPhone);
        if (!legacyUnchanged) {
            throw new ServiceException("负责人必须从队长角色账号中选择，联系电话由账号自动带出");
        }
    }

    private static String normalizeStatus(String value) {
        String status = trimToEmpty(value);
        if (status.isEmpty()) return "0";
        if (!"0".equals(status) && !"1".equals(status)) {
            throw new ServiceException("片区状态只能是 0-正常 或 1-停用");
        }
        return status;
    }

    private static void validateText(String value, int max, String label) {
        if (value != null && value.length() > max) {
            throw new ServiceException(label + "不能超过 " + max + " 个字符");
        }
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static List<Long> parsePlotIds(List<String> plotIds) {
        if (plotIds == null || plotIds.isEmpty() || plotIds.size() > 500) {
            throw new ServiceException("请选择 1 至 500 块地块");
        }
        List<Long> ids = new ArrayList<>(plotIds.size());
        for (String raw : plotIds) {
            String text = trimToEmpty(raw);
            if (!text.matches("[1-9][0-9]{0,18}")) {
                throw new ServiceException("地块编号格式无效：" + raw);
            }
            ids.add(Long.parseLong(text));
        }
        if (new HashSet<>(ids).size() != ids.size()) {
            throw new ServiceException("请勿重复选择同一地块");
        }
        return ids;
    }
}

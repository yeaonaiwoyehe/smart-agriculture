package com.agri.cms.system.service.village;

import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.system.domain.vo.LandVillageRow;
import com.agri.cms.system.mapper.VillageManageMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 行政村字典维护（新增 + 列表），以及地块归村由 LandPlotServiceImpl 直接调用 Mapper。
 */
@Service
public class VillageManageService {

    private final VillageManageMapper mapper;

    public VillageManageService(VillageManageMapper mapper) {
        this.mapper = mapper;
    }

    public List<LandVillageRow> list() {
        return mapper.listVillages();
    }

    /**
     * 新增行政村；编号由现有 12 位村编码最大值 +1 生成，保证满足
     * land_plot_group_check 的 ^[0-9]{12}$ 约束。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createVillage(String name, Long operatorId) {
        String normalized = name == null ? "" : name.trim();
        if (normalized.isEmpty()) {
            throw new ServiceException("请填写行政村名称");
        }
        if (normalized.length() > 30) {
            throw new ServiceException("行政村名称不能超过 30 个字符");
        }
        if (mapper.countByName(normalized) > 0) {
            throw new ServiceException("行政村已存在：" + normalized);
        }
        long next = mapper.maxCode() + 1;
        String code = null;
        for (int i = 0; i < 50; i++) {
            String candidate = String.valueOf(next + i);
            if (candidate.length() != 12) break;
            if (mapper.countByCode(candidate) == 0) {
                code = candidate;
                break;
            }
        }
        if (code == null) {
            throw new ServiceException("行政村编号已用尽，请联系管理员");
        }
        mapper.insertVillage(code, normalized, String.valueOf(operatorId));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("code", code);
        result.put("name", normalized);
        return result;
    }
}

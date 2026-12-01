package com.agri.cms.system.service;

import com.agri.cms.system.domain.vo.ReportVO;
import com.agri.cms.system.service.playback.PlaybackModels.Actor;

import java.time.LocalDate;

/** B-13 报表统计及 B-14 多维筛选。 */
public interface ReportService {
    record Criteria(String district, String workType, String operator) { }

    ReportVO buildReport(String dimension, LocalDate start, LocalDate end, Actor actor, Criteria criteria);
}

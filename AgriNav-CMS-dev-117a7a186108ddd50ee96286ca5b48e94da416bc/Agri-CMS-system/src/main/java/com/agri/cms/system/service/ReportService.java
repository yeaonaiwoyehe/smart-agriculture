package com.agri.cms.system.service;

import com.agri.cms.system.domain.vo.ReportVO;
import com.agri.cms.system.service.playback.PlaybackModels.Actor;

import java.time.LocalDate;

/** B-13 统计报表服务。 */
public interface ReportService {
    ReportVO buildReport(String dimension, LocalDate start, LocalDate end, Actor actor);
}

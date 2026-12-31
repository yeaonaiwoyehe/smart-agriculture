package com.agri.cms.system.service;

import com.agri.cms.ai.agent.AgentTaskClaim;
import com.agri.cms.ai.agent.mapper.AgentTaskClaimMapper;
import com.agri.cms.common.core.domain.entity.SysUser;
import com.agri.cms.common.enums.UserStatus;
import com.agri.cms.common.exception.ServiceException;
import com.agri.cms.system.domain.FarmWork;
import com.agri.cms.system.domain.WorkDispatch;
import com.agri.cms.system.domain.dto.DispatchRequest;
import com.agri.cms.system.mapper.FarmWorkInfoMapper;
import com.agri.cms.system.mapper.SysUserMapper;
import com.agri.cms.system.mapper.WorkDispatchMapper;
import org.junit.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.*;

public class DispatchDisabledOperatorTest {
    @Test
    public void staleSelectionCannotDispatchToAnOperatorWhoWasDisabled() {
        WorkDispatchMapper dispatches = mock(WorkDispatchMapper.class);
        FarmWorkInfoMapper works = mock(FarmWorkInfoMapper.class);
        SysUserMapper users = mock(SysUserMapper.class);
        AgentTaskClaimMapper claims = mock(AgentTaskClaimMapper.class);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(works.selectById("test-work")).thenReturn(new FarmWork());
        SysUser disabled = new SysUser(42L);
        disabled.setStatus(UserStatus.DISABLE.getCode());
        when(users.selectAssigneeForUpdate(42L)).thenReturn(disabled);
        DispatchService service = new DispatchService(dispatches, works, null, users,
                null, claims, null, null, null, transactions);

        DispatchRequest request = new DispatchRequest();
        request.setFarmWorkId("test-work");
        request.setAssigneeId(42L);
        ServiceException result = assertThrows(ServiceException.class, () -> service.dispatchOne(request, "1"));

        assertEquals("该机手已停用，请选择其他机手", result.getMessage());
        verify(dispatches, never()).insert(any(WorkDispatch.class));
        verify(claims, never()).insert(any(AgentTaskClaim.class));
        verify(transactions).rollback(any());
    }
}

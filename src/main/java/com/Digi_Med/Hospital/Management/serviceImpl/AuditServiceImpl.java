package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.models.AuditEvent;
import com.Digi_Med.Hospital.Management.repository.AuditEventRepository;
import com.Digi_Med.Hospital.Management.security.AppUserPrincipal;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Clock;

@Service
@RequiredArgsConstructor
public class AuditServiceImpl implements AuditService {

    private final AuditEventRepository repository;
    private final CurrentUser currentUser;
    private final Clock clock;

    @Override
    @Transactional(propagation = Propagation.REQUIRED)
    public void record(String action, String entityType, Object entityId, Long patientId, String details) {
        repository.save(build(action, entityType, entityId, patientId, details));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordView(String entityType, Object entityId, Long patientId, String details) {
        repository.save(build("VIEW", entityType, entityId, patientId, details));
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordIndependent(String action, String entityType, Object entityId, Long patientId, String details) {
        repository.save(build(action, entityType, entityId, patientId, details));
    }

    private AuditEvent build(String action, String entityType, Object entityId, Long patientId, String details) {
        AuditEvent e = new AuditEvent();
        currentUser.find().ifPresentOrElse(u -> fillUser(e, u), () -> e.setUsername("system"));
        e.setAction(action);
        e.setEntityType(entityType);
        e.setEntityId(entityId == null ? null : String.valueOf(entityId));
        e.setPatientId(patientId);
        e.setAt(clock.instant());
        e.setDetails(details == null ? null : details.length() > 5000 ? details.substring(0, 5000) : details);
        e.setIp(clientIp());
        return e;
    }

    private static void fillUser(AuditEvent e, AppUserPrincipal u) {
        e.setUserId(u.id());
        e.setUsername(u.email());
        e.setRole(u.role().name());
    }

    private static String clientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest req = attrs.getRequest();
            String fwd = req.getHeader("X-Forwarded-For");
            return fwd != null && !fwd.isBlank() ? fwd.split(",")[0].trim() : req.getRemoteAddr();
        }
        return null;
    }
}

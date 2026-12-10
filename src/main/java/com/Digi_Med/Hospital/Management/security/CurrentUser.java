package com.Digi_Med.Hospital.Management.security;

import com.Digi_Med.Hospital.Management.exception.ApiException;
import com.Digi_Med.Hospital.Management.models.Role;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.util.Optional;

/** Access to the signed-in staff member inside services. */
@Component
public class CurrentUser {

    public AppUserPrincipal get() {
        return find().orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Sign in to continue."));
    }

    public Optional<AppUserPrincipal> find() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AppUserPrincipal p) {
            return Optional.of(p);
        }
        return Optional.empty();
    }

    public Long id() {
        return get().id();
    }

    public Role role() {
        return get().role();
    }

    public boolean isClinical() {
        return get().role().isClinical();
    }

    /** The doctor profile of the signed-in user; fails for non-doctors. */
    public Long requireDoctorId() {
        Long id = get().doctorId();
        if (id == null) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Only doctors can do this.");
        }
        return id;
    }
}

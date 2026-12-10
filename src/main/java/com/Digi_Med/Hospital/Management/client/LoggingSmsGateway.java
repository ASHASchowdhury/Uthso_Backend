package com.Digi_Med.Hospital.Management.client;

import com.Digi_Med.Hospital.Management.config.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Default gateway: logs a masked number instead of sending. Accepts only when utsho.sms.enabled=true,
 * so development never pretends a message was delivered. A real provider adapter should be marked @Primary.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LoggingSmsGateway implements SmsGateway {

    private final AppProperties props;

    @Override
    public boolean send(String mobile, String text) {
        String masked = mobile == null || mobile.length() < 4 ? "?" : "*******" + mobile.substring(mobile.length() - 4);
        log.info("SMS to {} ({} chars){}", masked, text.length(), props.sms().enabled() ? "" : " [not sent: utsho.sms.enabled=false]");
        return props.sms().enabled();
    }
}

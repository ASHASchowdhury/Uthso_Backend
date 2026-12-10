package com.Digi_Med.Hospital.Management.client;

/** Outbound SMS. Replace LoggingSmsGateway with the hospital's SMS provider adapter. */
public interface SmsGateway {

    /** @return true if accepted for delivery */
    boolean send(String mobile, String text);
}

package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.client.SmsGateway;
import com.Digi_Med.Hospital.Management.config.AppProperties;
import com.Digi_Med.Hospital.Management.models.Appointment;
import com.Digi_Med.Hospital.Management.models.Doctor;
import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.SmsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class SmsServiceImpl implements SmsService {

    private static final String[] BN_MONTHS = {"জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন", "জুলাই",
            "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর"};
    private static final DateTimeFormatter EN = DateTimeFormatter.ofPattern("d MMM yyyy 'at' HH:mm", Locale.ENGLISH);

    private final SmsGateway gateway;
    private final AuditService audit;
    private final AppProperties props;
    private final Clock clock;

    @Override
    public String appointmentText(Appointment a, boolean reminder) {
        ZonedDateTime t = a.getStartAt().atZone(clock.getZone());
        Doctor d = a.getDoctor();
        String place = d.getRoom() == null ? props.hospitalName() : props.hospitalName() + ", " + d.getRoom();
        if (a.getPatient().getMessageLanguage() == Patient.MessageLanguage.EN) {
            return (reminder ? "Reminder: " : "") + "Your appointment is on " + t.format(EN) + " with " + d.getFullName()
                    + ", " + place + ". Ref " + a.getAppointmentNumber() + ".";
        }
        String date = bnDigits(t.getDayOfMonth() + " ") + BN_MONTHS[t.getMonthValue() - 1] + " " + bnDigits(String.valueOf(t.getYear()));
        String time = bnDigits(String.format("%02d:%02d", t.getHour(), t.getMinute()));
        return (reminder ? "স্মরণ করিয়ে দিচ্ছি: " : "") + "আপনার অ্যাপয়েন্টমেন্ট " + date + ", সময় " + time + ", "
                + d.getFullName() + ", " + place + "। রেফারেন্স " + a.getAppointmentNumber() + "।";
    }

    @Override
    public boolean sendAppointment(Appointment a, boolean reminder) {
        Patient p = a.getPatient();
        if (!p.isConsentSms()) {
            return false;
        }
        boolean sent = gateway.send(p.getMobile(), appointmentText(a, reminder));
        audit.record(reminder ? "SMS_REMINDER" : "SMS", "Appointment", a.getId(), p.getId(),
                "lang=" + p.getMessageLanguage() + ", sent=" + sent);
        return sent;
    }

    static String bnDigits(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (char c : s.toCharArray()) {
            sb.append(c >= '0' && c <= '9' ? (char) ('০' + (c - '0')) : c);
        }
        return sb.toString();
    }
}

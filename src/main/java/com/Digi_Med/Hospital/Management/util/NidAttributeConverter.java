package com.Digi_Med.Hospital.Management.util;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.springframework.stereotype.Component;

/** Transparently encrypts Patient.nid (Spring-managed through Hibernate's bean container). */
@Component
@Converter
public class NidAttributeConverter implements AttributeConverter<String, String> {

    private final NidCrypto crypto;

    public NidAttributeConverter(NidCrypto crypto) {
        this.crypto = crypto;
    }

    @Override
    public String convertToDatabaseColumn(String attribute) {
        return crypto.encrypt(attribute);
    }

    @Override
    public String convertToEntityAttribute(String dbData) {
        return crypto.decrypt(dbData);
    }
}

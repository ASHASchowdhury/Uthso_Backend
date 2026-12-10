package com.Digi_Med.Hospital.Management.util;

import com.fasterxml.jackson.core.type.TypeReference;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.ArrayList;
import java.util.List;

/** Stores a List<String> as a JSON array in a varchar column. Null stays null (= "not in report"). */
@Converter
public class StringListConverter implements AttributeConverter<List<String>, String> {

    @Override
    public String convertToDatabaseColumn(List<String> attribute) {
        return attribute == null ? null : Json.write(attribute);
    }

    @Override
    public List<String> convertToEntityAttribute(String dbData) {
        return dbData == null ? null : new ArrayList<>(Json.read(dbData, new TypeReference<List<String>>() { }));
    }
}

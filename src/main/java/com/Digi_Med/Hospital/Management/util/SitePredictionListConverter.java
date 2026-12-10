package com.Digi_Med.Hospital.Management.util;

import com.Digi_Med.Hospital.Management.models.SitePrediction;
import com.fasterxml.jackson.core.type.TypeReference;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.ArrayList;
import java.util.List;

@Converter
public class SitePredictionListConverter implements AttributeConverter<List<SitePrediction>, String> {

    @Override
    public String convertToDatabaseColumn(List<SitePrediction> attribute) {
        return attribute == null ? null : Json.write(attribute);
    }

    @Override
    public List<SitePrediction> convertToEntityAttribute(String dbData) {
        return dbData == null ? new ArrayList<>()
                : new ArrayList<>(Json.read(dbData, new TypeReference<List<SitePrediction>>() { }));
    }
}

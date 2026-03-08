package com.faisal.ragapi.config;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = false)
public class FloatArrayToVectorConverter
        implements AttributeConverter<float[], String> {

    /** float[] → "[0.1,0.2,...]"  (PgVector wire format) */
    @Override
    public String convertToDatabaseColumn(float[] attr) {
        if (attr == null) return null;
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < attr.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(String.format("%.8f", attr[i]));
        }
        return sb.append("]").toString();
    }

    /** "[0.1,0.2,...]" → float[] */
    @Override
    public float[] convertToEntityAttribute(String dbData) {
        if (dbData == null) return null;
        String inner = dbData.substring(1, dbData.length() - 1);
        String[] parts = inner.split(",");
        float[] result = new float[parts.length];
        for (int i = 0; i < parts.length; i++)
            result[i] = Float.parseFloat(parts[i].trim());
        return result;
    }
}

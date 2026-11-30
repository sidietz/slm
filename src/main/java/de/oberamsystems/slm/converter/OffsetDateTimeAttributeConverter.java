package de.oberamsystems.slm.converter;

import java.time.OffsetDateTime;
import org.jspecify.annotations.Nullable;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import de.oberamsystems.slm.config.TimeZoneConfig;

@Converter(autoApply = true)
public class OffsetDateTimeAttributeConverter implements AttributeConverter<@Nullable OffsetDateTime, @Nullable OffsetDateTime> {

	@Override
	public @Nullable OffsetDateTime convertToDatabaseColumn(@Nullable OffsetDateTime attribute) {
		return attribute;
	}

	@Override
	public @Nullable OffsetDateTime convertToEntityAttribute(@Nullable OffsetDateTime dbData) {
		if (dbData == null) {
			return null;
		}
		return dbData.atZoneSameInstant(TimeZoneConfig.getZoneId()).toOffsetDateTime();
	}
}

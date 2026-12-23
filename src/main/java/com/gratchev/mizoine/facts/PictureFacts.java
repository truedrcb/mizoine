package com.gratchev.mizoine.facts;

import java.io.IOException;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.Directory;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifDirectoryBase;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.drew.metadata.exif.ExifSubIFDDirectory;
import com.drew.metadata.exif.GpsDirectory;
import com.drew.metadata.file.FileTypeDirectory;

/**
 * f28 step 2 (D2, D3, D5): a picture's facts from its EXIF and its header, read with metadata-extractor: its type,
 * when and with what it was taken, its size in pixels, and where (D3: the position too). Pure: a file in, facts out.
 */
public final class PictureFacts {

	/** EXIF's way of writing a time. */
	private static final DateTimeFormatter EXIF_TIME = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss");
	/** About 10 cm: more digits are noise of the fractions EXIF stores. */
	private static final double DEGREE_DIGITS = 1e6;
	private static final String WIDTH = "Image Width";
	private static final String HEIGHT = "Image Height";

	private PictureFacts() {
	}

	/** @return empty for a file that is no picture metadata-extractor knows */
	public static Optional<Facts> of(final Path file) {
		final Metadata metadata;
		try {
			metadata = ImageMetadataReader.readMetadata(file.toFile());
		} catch (final IOException | ImageProcessingException e) {
			return Optional.empty();
		}
		final Facts.Builder facts = Facts.builder();
		facts.text("type", text(metadata, FileTypeDirectory.class, FileTypeDirectory.TAG_DETECTED_FILE_MIME_TYPE));
		taken(metadata, facts);
		facts.text("camera", camera(metadata));
		facts.text("lens", text(metadata, ExifSubIFDDirectory.class, ExifDirectoryBase.TAG_LENS_MODEL));
		facts.text("exposure", exposure(metadata));
		facts.number("width", size(metadata, WIDTH));
		facts.number("height", size(metadata, HEIGHT));
		Optional.ofNullable(metadata.getFirstDirectoryOfType(GpsDirectory.class)).map(GpsDirectory::getGeoLocation)
				.filter(location -> !location.isZero())
				.ifPresent(location -> facts.position(degrees(location.getLatitude()), degrees(location.getLongitude())));
		return Optional.of(facts.build());
	}

	/** With its offset where the camera wrote one; else as its clock showed. */
	private static void taken(final Metadata metadata, final Facts.Builder facts) {
		final String time = text(metadata, ExifSubIFDDirectory.class, ExifDirectoryBase.TAG_DATETIME_ORIGINAL);
		if (time == null) {
			return;
		}
		final String offset = text(metadata, ExifSubIFDDirectory.class, ExifDirectoryBase.TAG_TIME_ZONE_ORIGINAL);
		try {
			final LocalDateTime local = LocalDateTime.parse(time, EXIF_TIME);
			if (offset == null) {
				facts.time("taken", local);
			} else {
				facts.time("taken", OffsetDateTime.of(local, ZoneOffset.of(offset)));
			}
		} catch (final DateTimeException e) {
			// not a time ("0000:00:00 00:00:00"), or no offset ("+25:00"): no fact
		}
	}

	/** The maker, then the model, unless the model names its maker already. */
	private static String camera(final Metadata metadata) {
		final String make = text(metadata, ExifIFD0Directory.class, ExifDirectoryBase.TAG_MAKE);
		final String model = text(metadata, ExifIFD0Directory.class, ExifDirectoryBase.TAG_MODEL);
		if (make == null || model != null && model.startsWith(make)) {
			return model;
		}
		return model == null ? make : make + " " + model;
	}

	/** Time, aperture and sensitivity in the words metadata-extractor gives them: "1/120 sec, f/1.7, ISO 100". */
	private static String exposure(final Metadata metadata) {
		final ExifSubIFDDirectory exif = metadata.getFirstDirectoryOfType(ExifSubIFDDirectory.class);
		if (exif == null) {
			return null;
		}
		final String iso = exif.getString(ExifDirectoryBase.TAG_ISO_EQUIVALENT);
		return Stream.of(exif.getDescription(ExifDirectoryBase.TAG_EXPOSURE_TIME),
				exif.getDescription(ExifDirectoryBase.TAG_FNUMBER), iso == null ? null : "ISO " + iso)
				.filter(part -> part != null).collect(Collectors.joining(", "));
	}

	/** From the picture's own header (JPEG, PNG, WebP …), never from EXIF, whose sizes may be of a thumbnail. */
	private static Integer size(final Metadata metadata, final String name) {
		for (final Directory directory : metadata.getDirectories()) {
			if (directory instanceof ExifDirectoryBase) {
				continue;
			}
			for (final com.drew.metadata.Tag tag : directory.getTags()) {
				if (name.equals(tag.getTagName())) {
					return directory.getInteger(tag.getTagType());
				}
			}
		}
		return null;
	}

	private static String text(final Metadata metadata, final Class<? extends Directory> type, final int tag) {
		final Directory directory = metadata.getFirstDirectoryOfType(type);
		return directory == null ? null : directory.getString(tag);
	}

	private static double degrees(final double value) {
		return Math.round(value * DEGREE_DIGITS) / DEGREE_DIGITS;
	}
}

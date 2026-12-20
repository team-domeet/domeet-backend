package com.domeet.backend.domain.user.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.image.JpegNormalizer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ProfilePhotoStorage {

	private final String directory;

	public ProfilePhotoStorage(@Value("${domeet.signup.photo-directory:}") String directory) {
		this.directory = directory;
	}

	public UUID upload(long userId, MultipartFile photo) {
		return upload(userId, photo, false);
	}

	public UUID uploadForEdit(long userId, MultipartFile photo) {
		return upload(userId, photo, true);
	}

	private UUID upload(long userId, MultipartFile photo, boolean verifyContentType) {
		if (photo.isEmpty() || photo.getSize() > 10L * 1024 * 1024) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		byte[] image = JpegNormalizer.normalize(photo, verifyContentType).data();
		UUID id = UUID.randomUUID();
		Path file = path(userId, id);
		try {
			Files.createDirectories(file.getParent());
			Files.write(file, image, StandardOpenOption.CREATE_NEW);
			return id;
		} catch (IOException exception) {
			throw new CustomException(ErrorCode.SIGNUP_PHOTO_UNAVAILABLE, exception);
		}
	}

	public String requireOwnedPhoto(long userId, UUID id) {
		if (!Files.isRegularFile(path(userId, id))) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		return userId + "/" + id + ".jpg";
	}

	public byte[] copyForReport(String key) {
		return readPhoto(key, ErrorCode.REPORT_PHOTO_UNAVAILABLE, ErrorCode.REPORT_PHOTO_UNAVAILABLE);
	}

	public byte[] readPublishedPhoto(String key) {
		return readPhoto(key, ErrorCode.PROFILE_PHOTO_NOT_FOUND, ErrorCode.PROFILE_PHOTO_UNAVAILABLE);
	}

	private byte[] readPhoto(String key, ErrorCode missing, ErrorCode unavailable) {
		if (directory.isBlank()) {
			throw new CustomException(unavailable);
		}
		if (key == null || !key.matches("[1-9][0-9]{0,18}/[0-9a-fA-F-]{36}\\.jpg")) {
			throw new CustomException(missing);
		}
		String[] parts = key.split("/");
		try {
			Path file = path(Long.parseLong(parts[0]), UUID.fromString(parts[1].substring(0, 36)));
			if (!Files.isDirectory(file.getParent(), LinkOption.NOFOLLOW_LINKS)
					|| !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
				throw new CustomException(missing);
			}
			try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
				int limit = 10 * 1024 * 1024;
				byte[] data = input.readNBytes(limit + 1);
				if (data.length == 0 || data.length > limit) {
					throw new CustomException(unavailable);
				}
				return data;
			}
		} catch (NoSuchFileException | IllegalArgumentException exception) {
			throw new CustomException(missing, exception);
		} catch (IOException exception) {
			throw new CustomException(unavailable, exception);
		}
	}

	public void removeMemberPhotos(long userId) {
		if (directory.isBlank()) {
			return;
		}
		Path folder = Path.of(directory).resolve(Long.toString(userId));
		try {
			if (!Files.readAttributes(folder, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isDirectory()) {
				throw new CustomException(ErrorCode.SIGNUP_PHOTO_UNAVAILABLE);
			}
			try (var entries = Files.newDirectoryStream(folder, "*.jpg")) {
				for (Path file : entries) {
					Files.deleteIfExists(file);
				}
			}
		} catch (NoSuchFileException exception) {
			// No draft photos were uploaded, or a prior cleanup already removed the directory.
		} catch (IOException | java.nio.file.DirectoryIteratorException exception) {
			throw new CustomException(ErrorCode.SIGNUP_PHOTO_UNAVAILABLE, exception);
		}
	}

	private Path path(long userId, UUID id) {
		if (directory.isBlank()) {
			throw new CustomException(ErrorCode.SIGNUP_PHOTO_UNAVAILABLE);
		}
		return Path.of(directory).resolve(Long.toString(userId)).resolve(id + ".jpg");
	}

}

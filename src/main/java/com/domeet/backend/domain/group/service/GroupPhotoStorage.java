package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.user.service.ProfilePhotoStorage;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.nio.file.Path;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class GroupPhotoStorage {
	private static final String PREFIX = "group-photos/";
	private final ProfilePhotoStorage groupFiles;
	private final ProfilePhotoStorage legacyPhotos;

	public GroupPhotoStorage(@Value("${domeet.signup.photo-directory:}") String directory,
			ProfilePhotoStorage legacyPhotos) {
		this.legacyPhotos = legacyPhotos;
		this.groupFiles = new ProfilePhotoStorage(directory.isBlank() ? "" : Path.of(directory).resolve("group-photos").toString());
	}

	public String upload(long userId, MultipartFile photo) {
		try {
			UUID id = groupFiles.upload(userId, photo);
			return PREFIX + userId + "/" + id + ".jpg";
		} catch (CustomException exception) {
			if (exception.getErrorCode() == ErrorCode.SIGNUP_PHOTO_UNAVAILABLE) {
				throw new CustomException(ErrorCode.GROUP_PHOTO_UNAVAILABLE, exception);
			}
			throw exception;
		}
	}

	public void requireOwned(long userId, String key) {
		String ownerPrefix = PREFIX + userId + "/";
		if (key == null || !key.startsWith(ownerPrefix) || !key.endsWith(".jpg")) {
			throw new CustomException(ErrorCode.INVALID_GROUP_PHOTO);
		}
		try {
			String id = key.substring(ownerPrefix.length(), key.length() - 4);
			var photoId = UUID.fromString(id);
			if (!photoId.toString().equals(id)) throw new IllegalArgumentException();
			groupFiles.requireOwnedPhoto(userId, photoId);
		} catch (IllegalArgumentException exception) {
			throw new CustomException(ErrorCode.INVALID_GROUP_PHOTO, exception);
		} catch (CustomException exception) {
			throw new CustomException(exception.getErrorCode() == ErrorCode.SIGNUP_PHOTO_UNAVAILABLE
					? ErrorCode.GROUP_PHOTO_UNAVAILABLE : ErrorCode.INVALID_GROUP_PHOTO, exception);
		}
	}

	public byte[] readPublishedPhoto(String key) {
		if (key != null && key.startsWith(PREFIX)) {
			return groupFiles.readPublishedPhoto(key.substring(PREFIX.length()));
		}
		return legacyPhotos.readPublishedPhoto(key);
	}

	public byte[] copyForReport(String key) {
		if (key != null && key.startsWith(PREFIX)) {
			return groupFiles.copyForReport(key.substring(PREFIX.length()));
		}
		return legacyPhotos.copyForReport(key);
	}
}

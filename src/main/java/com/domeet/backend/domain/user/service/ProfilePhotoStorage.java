package com.domeet.backend.domain.user.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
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
		byte[] image = normalize(photo, verifyContentType);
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

	private Path path(long userId, UUID id) {
		if (directory.isBlank()) {
			throw new CustomException(ErrorCode.SIGNUP_PHOTO_UNAVAILABLE);
		}
		return Path.of(directory).resolve(Long.toString(userId)).resolve(id + ".jpg");
	}

	private byte[] normalize(MultipartFile photo, boolean verifyContentType) {
		try (var stream = photo.getInputStream(); var input = new MemoryCacheImageInputStream(stream)) {
			var readers = ImageIO.getImageReaders(input);
			if (!readers.hasNext()) {
				throw new CustomException(ErrorCode.INVALID_REQUEST);
			}
			var reader = readers.next();
			try {
				String format = reader.getFormatName();
				if (!format.equalsIgnoreCase("JPEG") && !format.equalsIgnoreCase("PNG")
						&& !format.equalsIgnoreCase("HEIC") && !format.equalsIgnoreCase("HEIF")) {
					throw new CustomException(ErrorCode.INVALID_REQUEST);
				}
				if (verifyContentType && !matchesContentType(format, photo.getContentType())) {
					throw new CustomException(ErrorCode.INVALID_REQUEST);
				}
				reader.setInput(input, true, true);
				int width = reader.getWidth(0);
				int height = reader.getHeight(0);
				if ((long) width * height > 25_000_000) {
					throw new CustomException(ErrorCode.INVALID_REQUEST);
				}
				var parameters = reader.getDefaultReadParam();
				int sample = Math.max(1, (Math.max(width, height) + 1599) / 1600);
				parameters.setSourceSubsampling(sample, sample, 0, 0);
				var source = reader.read(0, parameters);
				var rgb = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
				Graphics2D graphics = rgb.createGraphics();
				try {
					graphics.drawImage(source, 0, 0, java.awt.Color.WHITE, null);
				} finally {
					graphics.dispose();
				}
				var output = new ByteArrayOutputStream();
				ImageIO.write(rgb, "JPEG", output);
				return output.toByteArray();
			} finally {
				reader.dispose();
			}
		} catch (IOException exception) {
			throw new CustomException(ErrorCode.INVALID_REQUEST, exception);
		}
	}

	private boolean matchesContentType(String format, String contentType) {
		return switch (format.toUpperCase(java.util.Locale.ROOT)) {
			case "JPEG" -> "image/jpeg".equalsIgnoreCase(contentType);
			case "PNG" -> "image/png".equalsIgnoreCase(contentType);
			case "HEIC", "HEIF" -> "image/heic".equalsIgnoreCase(contentType) || "image/heif".equalsIgnoreCase(contentType);
			default -> false;
		};
	}
}

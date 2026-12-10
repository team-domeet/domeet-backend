package com.domeet.backend.global.image;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.web.multipart.MultipartFile;

public final class JpegNormalizer {
	private JpegNormalizer() {
	}

	public record Image(byte[] data, int width, int height) {
	}

	public static Image normalize(MultipartFile photo, boolean verifyContentType) {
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
				return new Image(output.toByteArray(), rgb.getWidth(), rgb.getHeight());
			} finally {
				reader.dispose();
			}
		} catch (IOException exception) {
			throw new CustomException(ErrorCode.INVALID_REQUEST, exception);
		}
	}

	private static boolean matchesContentType(String format, String contentType) {
		return switch (format.toUpperCase(java.util.Locale.ROOT)) {
			case "JPEG" -> "image/jpeg".equalsIgnoreCase(contentType);
			case "PNG" -> "image/png".equalsIgnoreCase(contentType);
			case "HEIC", "HEIF" -> "image/heic".equalsIgnoreCase(contentType) || "image/heif".equalsIgnoreCase(contentType);
			default -> false;
		};
	}
}

package com.domeet.backend.domain.chat.entity;

import com.domeet.backend.global.image.JpegNormalizer;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "chat_message_images")
public class ChatMessageImage {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private long messageId;
	private short displayOrder;
	private int width;
	private int height;
	private byte[] data;
	private Instant createdAt;

	protected ChatMessageImage() {
	}

	public ChatMessageImage(long messageId, short displayOrder, JpegNormalizer.Image image, Instant createdAt) {
		this.messageId = messageId;
		this.displayOrder = displayOrder;
		this.width = image.width();
		this.height = image.height();
		this.data = image.data();
		this.createdAt = createdAt;
	}
}

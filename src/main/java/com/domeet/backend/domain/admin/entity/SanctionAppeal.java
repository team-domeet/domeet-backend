package com.domeet.backend.domain.admin.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "sanction_appeals")
public class SanctionAppeal {
	@Id
	private Long id;

	protected SanctionAppeal() {
	}
}

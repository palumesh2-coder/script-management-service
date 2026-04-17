package com.mastercard.mfn.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.GenericGenerator;

import java.util.UUID;

@Entity
@Data
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "schm_rl_grant", schema = "mfn_config_owner")
public class SchemaRoleEntity {
  @Id
  @GeneratedValue(generator = "UUID")
  @GenericGenerator(name = "UUID", strategy = "org.hibernate.id.UUIDGenerator")
  @Column(name = "schm_id")
  private UUID id;

  @Column(name = "schm_nam", nullable = false)
  private String schemaName;

  @Column(name = "read_rl", nullable = false)
  private String readRole;

  @Column(name = "write_rl", nullable = false)
  private String writeRole;
}

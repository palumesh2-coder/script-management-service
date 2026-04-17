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

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Data
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "SCRPT_DTL", schema = "mfn_config_owner")
public class ScriptFileCreationEntity {
  @Id
  @GeneratedValue(generator = "UUID")
  @GenericGenerator(name = "UUID", strategy = "org.hibernate.id.UUIDGenerator")
  @Column(name = "SCRPT_ID")
  private UUID id;

  @Column(name = "ftr_id", nullable = false)
  private String featureId;

  @Column(name = "story_id", nullable = false)
  private String storyId;

  @Column(name = "schm", nullable = false)
  private String schm;

  @Column(name = "scrpt_type", nullable = false)
  private String scriptType;

  @Column(name = "file_nam", nullable = false)
  private String fileName;

  @Column(name = "file_cntn", nullable = false)
  private byte[] fileContent;

  @Column(name = "dt_crte", nullable = false)
  private OffsetDateTime createdDate;

  @Column(name = "dt_updt", nullable = false)
  private OffsetDateTime updatedDate;

  @Column(name = "num_of_apnd", nullable = false)
  private int numberOfAppend;

  @Column(name = "crte_user", nullable = false)
  private String createdUser;

  @Column(name = "ltst_updt_user", nullable = false)
  private String lastUpdatedUser;

  @Column(name = "is_released", nullable = false)
  private Boolean isReleased;

  @Column(name = "num_of_new_tbl", nullable = false)
  private int numberOfNewTable;

  @Column(name = "num_of_new_indx", nullable = false)
  private int numberOfNewIndex;

  @Column(name = "num_of_new_vw", nullable = false)
  private int numberOfNewView;

  @Column(name = "num_of_new_mv", nullable = false)
  private int numberOfNewMv;

  @Column(name = "num_of_new_pr", nullable = false)
  private int numberOfNewFunction;

  @Column(name = "num_of_new_sq", nullable = false)
  private int numberOfNewSequence;

  @Column(name = "num_of_altr_tbl", nullable = false)
  private int numberOfAltrTable;

  @Column(name = "num_of_altr_mv", nullable = false)
  private int numberOfModifyMV;

  @Column(name = "num_of_altr_vw", nullable = false)
  private int numberOfModifyView;

  @Column(name = "num_of_altr_sq", nullable = false)
  private int numberOfModifySequence;

  @Column(name = "num_of_altr_pr", nullable = false)
  private int numberOfModifyFunction;

  @Column(name = "num_of_altr_indx", nullable = false)
  private int numberOfModifyIndex;

  @Column(name = "view_or_prcdr_bkp")
    private String viewOrProcedureBackup;
}

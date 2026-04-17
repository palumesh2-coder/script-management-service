-- mfn_config_owner.scrpt_dtl definition
-- DROP TABLE mfn_config_owner.scrpt_dtl;

CREATE TABLE mfn_config_owner.scrpt_dtl(
	scrpt_id uuid NOT NULL,
	ftr_id varchar(100) NOT NULL,
	story_id varchar(100) NULL,
	schm varchar(100) NOT NULL,
	scrpt_type varchar(100) NOT NULL,
	file_nam varchar(100) NOT NULL,
	file_cntn bytea NULL,
	dt_crte timestamp NOT NULL,
	dt_updt timestamp NOT NULL,
	num_of_apnd int4 NOT NULL DEFAULT 0,
	crte_user varchar(100) NOT NULL,
	ltst_updt_user varchar(100) NOT NULL,
	is_released bool NOT NULL DEFAULT false,
	num_of_new_tbl int4 NULL,
	num_of_new_indx int4 NULL,
	num_of_new_mv int4 NULL,
	num_of_new_pr int4 NULL,
	num_of_new_vw int4 NULL,
	num_of_new_sq int4 NULL,
	num_of_altr_tbl int4 NULL,
	num_of_altr_mv int4 NULL,
	num_of_altr_vw int4 NULL,
	num_of_altr_sq int4 NULL,
	num_of_altr_pr int4 NULL,
	num_of_altr_indx int4 NULL,
	view_or_prcdr_bkp text NULL,
	CONSTRAINT ch0_scrpt_dtl CHECK (((scrpt_type)::text = ANY ((ARRAY['DDL'::character varying, 'DML'::character varying])::text[]))),
	CONSTRAINT pk_scrpt_dtl PRIMARY KEY (scrpt_id),
	CONSTRAINT uk0_scrpt_dtl UNIQUE (file_nam, is_released)
);

-- mfn_config_owner.schm_rl_grant definition

-- Drop table

-- DROP TABLE mfn_config_owner.schm_rl_grant;

CREATE TABLE mfn_config_owner.schm_rl_grant (
	schm_id uuid NOT NULL,
	schm_nam varchar(100) NOT NULL,
	read_rl varchar(100) NOT NULL,
	write_rl varchar(100) NULL,
	CONSTRAINT pk_schm_rl_grant PRIMARY KEY (schm_id),
	CONSTRAINT uk0_schm_rl_grant UNIQUE (schm_nam)
);

-- mfn_config_owner.data_model definition

-- DROP TABLE mfn_config_owner.data_model;

CREATE TABLE mfn_config_owner.data_model (
	id uuid NOT NULL DEFAULT gen_random_uuid(),
	actl_nam varchar(100) NOT NULL,
	shrt_nam varchar(100) NOT NULL,
	CONSTRAINT pk_data_model PRIMARY KEY (id)
);
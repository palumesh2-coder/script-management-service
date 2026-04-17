package com.mastercard.mfn.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ViewDetails {
    private String schemaName;
    private String viewName;
    private String definition;
}
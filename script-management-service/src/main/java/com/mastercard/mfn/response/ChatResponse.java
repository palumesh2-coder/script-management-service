package com.mastercard.mfn.response;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class ChatResponse {
    private String type; // PREVIEW or DOWNLOAD
    private Object data;
}
package com.mastercard.mfn.controller;

import com.mastercard.mfn.configuration.logging.CommonLogUtil;
import com.mastercard.mfn.configuration.logging.CommonLogger;
import com.mastercard.mfn.configuration.logging.CommonLoggerFactory;
import com.mastercard.mfn.request.CreateObjectRequestPayload;
import com.mastercard.mfn.request.DownloadRequestPayload;
import com.mastercard.mfn.service.ChatService;
import com.mastercard.mfn.service.ObjectCreationService;
import com.mastercard.mfn.service.SqlFileExecutorService;
import lombok.RequiredArgsConstructor;
import net.sf.jsqlparser.JSQLParserException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

@RestController
@RequiredArgsConstructor
@RequestMapping("/scripts")
public class ObjectCreationController {
    private static final CommonLogger LOGGER =
            CommonLoggerFactory.getLogger(ObjectCreationController.class);
    private final ObjectCreationService objectCreationService;
    private final SqlFileExecutorService sqlFileExecutorService;
    private final ChatService chatService;

    @PostMapping(value = "/create")
    public Mono<ResponseEntity<String>> createNewObject(
            @RequestBody CreateObjectRequestPayload body) {
        long startTime = System.currentTimeMillis();

        LOGGER.info(
                new CommonLogUtil.Builder()
                        .withMessage("Creation of DB objects for schema: " + body.getSchemaName())
                        .build()
                        .toString());
        try {
            return objectCreationService
                    .createNewObject(body)
                    .map(
                            createObjectResponse -> {
                                LOGGER.info(
                                        new CommonLogUtil.Builder()
                                                .withMessage("Received response: " + createObjectResponse.toString())
                                                .build()
                                                .toString());
                                return new ResponseEntity<>(createObjectResponse, HttpStatus.OK);
                            });
        } catch (JSQLParserException e) {
            throw new RuntimeException(e);
        }
    }

    @PostMapping(value = "/download")
    public Mono<ResponseEntity<byte[]>> downloadScript(@RequestBody DownloadRequestPayload body) {
        LOGGER.info(
                new CommonLogUtil.Builder()
                        .withMessage("Download scripts of: " + body.getSchemaName())
                        .build()
                        .toString());
        return objectCreationService
                .downloadScript(body)
                .map(downloadResponse -> new ResponseEntity<>(downloadResponse, HttpStatus.OK));
    }
}

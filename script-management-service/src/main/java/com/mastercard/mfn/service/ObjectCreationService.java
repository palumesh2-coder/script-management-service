package com.mastercard.mfn.service;

import com.mastercard.mfn.request.CreateObjectRequestPayload;
import com.mastercard.mfn.request.DownloadRequestPayload;
import net.sf.jsqlparser.JSQLParserException;
import reactor.core.publisher.Mono;

import java.util.List;

public interface ObjectCreationService {

    Mono<String> createNewObject(CreateObjectRequestPayload body)
            throws JSQLParserException;

    Mono<byte[]> downloadScript(DownloadRequestPayload body);

    List<String> dataModeling(CreateObjectRequestPayload requestPayload) throws JSQLParserException;

    Mono<Void> dbExecution(List<String> listOfSqlStatements);

    Mono<Void> executeDdl(String ddlString);

    Mono<Void> scriptFileAppendOrCreation(CreateObjectRequestPayload requestPayload, List<String> listOfSqlStatements);
}

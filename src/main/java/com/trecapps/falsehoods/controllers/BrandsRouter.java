package com.trecapps.falsehoods.controllers;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.trecapps.falsehoods.models.*;
import com.trecapps.falsehoods.services.BrandService;
import com.trecapps.falsehoods.services.FalsehoodSearchService;
import com.trecapps.falsehoods.services.WelcomeService;
import com.trecauth.common.model.AccountList;
import com.trecauth.common.model.TrecauthAuthentication;
import com.trecauth.common.model.UserAccount;
import jakarta.annotation.Nullable;
import lombok.Data;
import lombok.SneakyThrows;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;

import java.math.BigInteger;
import java.util.*;

@Component
public class BrandsRouter extends BaseRouter{

    @Autowired
    WelcomeService welcomeService;

    @Autowired
    BrandService brandService;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    FalsehoodSearchService falsehoodSearchService;

    @Value("${trecapps.image.url}")
    String imageUrl;
    @Value("${trecapps.falsehoods.url}")
    String falsehoodsUrl;
    @Value("${trecapps.falsehoods.base-path}")
    String falsehoodsPath;
    @Value("${trecapps.login.url}")
    String loginUrl;
    @Value("${trecapps.notify.url}")
    String notifyUrl;


    String convertObjectToString(Object o){
        try{
            return objectMapper.writeValueAsString(o);
        } catch(JsonProcessingException e){
            return null;
        }
    }

    @SneakyThrows
    Map<String, Object> getDataMap(FrontendData<?> data, @Nullable String accountId){
        Map<String, Object> dataMap = new HashMap<>();
        AccountList list = data.getAccountList();
        dataMap.put("list", list);
        dataMap.put("user", list == null ? null : list.getMainUserAccount());
        dataMap.put("imageServiceUrl", imageUrl);
        dataMap.put("falsehoodServiceUrl", falsehoodsUrl);
        dataMap.put("userServiceUrl", loginUrl);
        dataMap.put("baseUrl", falsehoodsPath);
        dataMap.put("notifyUrl", notifyUrl);
        dataMap.put("isResourceEmployee", list != null && list.getMainAccount().getPermissions().contains("RESOURCE_EMPLOYEE"));
        if(list != null){
            String profilePic = String.format("%s/Images/profile/%s", this.imageUrl, list.getCurrentAccount().getId());
            dataMap.put("profilePic", profilePic);
            UserAccount userAccount = list.getMainUserAccount();
            dataMap.put("credibility", userAccount == null ? BigInteger.ZERO : userAccount.getCredibility());
        } else {
            dataMap.put("credibility", BigInteger.ZERO);
        }

        prepAccounts(dataMap, list, accountId);

        prepStyles(dataMap, list);
        return dataMap;
    }

    private BrandComplete generateBlankBrandComplete(){
        BrandComplete ret = new BrandComplete();

        Brand brand = new Brand();
        brand.setDefaultLanguage("en-us");
//        brand.setReviewStage(ReviewStage.PRE_SUBMIT);
        ret.setMetadata(brand);

        BrandContent content = new BrandContent();
        content.setContent("");
        content.setImageDescription("");
        content.setMetadata(new HashMap<>());
        ret.setContent(content);

        return ret;
    }

    public Mono<ServerResponse> articleEditPage(ServerRequest request){
        Mono<FrontendData<BrandComplete>> thData = this.prepareData();

        thData = thData.flatMap((FrontendData<BrandComplete> frontendData) -> {
            String id = getPathVariable("id", request);

            Mono<BrandComplete> completeMono;

            if(id == null){
                completeMono = Mono.just(generateBlankBrandComplete());
            } else {
                completeMono = this.brandService.retrieveBrand(true, UUID.fromString(id));
            }

            return completeMono.map((BrandComplete bc) -> {
                frontendData.setData(bc);
                return frontendData;
            });
        });


        return thData.flatMap((FrontendData<BrandComplete> data) -> {
            Optional<String> optionalAccount = request.queryParam("accountId");
            Map<String, Object> dataMap = getDataMap(data, optionalAccount.orElse(null));

            BrandComplete complete = data.getData();

            dataMap.put("brandContent", complete.getContent());
            dataMap.put("metadata", complete.getMetadata());

            dataMap.put("currentURI", request.uri().getPath());

            return ServerResponse.ok().render("ArticleEdit", dataMap);
        });



    }

    public Mono<ServerResponse> articlePage(ServerRequest request) {
        String id = getPathVariable("id", request);
        if(id == null){
            return ServerResponse.badRequest().bodyValue("'id' is a required path variable!");

        }
        Mono<FrontendData<BrandComplete>> thData = this.prepareData();
        thData = thData.flatMap((FrontendData<BrandComplete> frontendData) -> {
            boolean hasAccess = false;
            // ToDo - determine if requester has access

            //
            return brandService.retrieveBrand(hasAccess, UUID.fromString(id))
                    .map((BrandComplete complete) -> {
                        frontendData.setData(complete);
                        return frontendData;
                    });
        });

        return thData.flatMap((FrontendData<BrandComplete> data) -> {
            Optional<String> optionalAccount = request.queryParam("accountId");
            Map<String, Object> dataMap = getDataMap(data, optionalAccount.orElse(null));

            BrandComplete complete = data.getData();

            boolean isResourceEmployee = false;
            if(data.getAccountList() != null){
                AccountList list = data.getAccountList();
                isResourceEmployee = list
                        .getAuthorities()
                        .stream()
                        .map(GrantedAuthority::getAuthority)
                        .toList()
                        .contains("RESOURCE_EMPLOYEE");
            }
            // ToDo - determine if requester has access

            dataMap.put("reviewStage", complete.getMetadata().getReviewStage().toString());
            dataMap.put("isResourceEmployee", isResourceEmployee);
            dataMap.put("brandPic", complete.getContent().getImageData());
            dataMap.put("imgDesc", complete.getContent().getImageDescription());
            dataMap.put("entries", complete.getContent().getMetaDataAsEntries());
            dataMap.put("brandContent", complete.getContent().getContent());
            dataMap.put("brandId", id);
            dataMap.put("brandName", complete.getMetadata().getNames().getFirst());


            dataMap.put("currentURI", request.uri().getPath());

            return ServerResponse.ok().render("Article", dataMap);
        });
    }

    @Data
    static class FalsehoodsFCountCombo {
        BrandComplete complete;
        BrandFalsehoodTable table;
    }

    public Mono<ServerResponse> brandFalsehoodCountPage(ServerRequest request) {
        String id = getPathVariable("id", request);
        if(id == null){
            return ServerResponse.badRequest().bodyValue("'id' is a required path variable!");

        }
        Mono<FrontendData<FalsehoodsFCountCombo>> thData = this.prepareData();
        thData = thData.flatMap((FrontendData<FalsehoodsFCountCombo> frontendData) -> {
            boolean hasAccess = false;
            // ToDo - determine if requester has access

            //
            return brandService.retrieveBrand(hasAccess, UUID.fromString(id))
                    .flatMap((BrandComplete complete) -> {
                        FalsehoodsFCountCombo combo = new FalsehoodsFCountCombo();
                        combo.complete = complete;
                        frontendData.setData(combo);

                        return this.falsehoodSearchService.searchCountByBrand(UUID.fromString(id))
                                .map((BrandFalsehoodTable table)-> {
                                    frontendData.getData().table = table;
                                    return frontendData;
                                });

                    });
        });

        return thData.flatMap((FrontendData<FalsehoodsFCountCombo> data) -> {
            Optional<String> optionalAccount = request.queryParam("accountId");
            Map<String, Object> dataMap = getDataMap(data, optionalAccount.orElse(null));

            FalsehoodsFCountCombo combo = data.getData();

            boolean isResourceEmployee = false;
            if(data.getAccountList() != null){
                AccountList list = data.getAccountList();
                isResourceEmployee = list
                        .getAuthorities()
                        .stream()
                        .map(GrantedAuthority::getAuthority)
                        .toList()
                        .contains("RESOURCE_EMPLOYEE");
            }
            // ToDo - determine if requester has access

            dataMap.put("reviewStage", combo.complete.getMetadata().getReviewStage().toString());
            dataMap.put("isResourceEmployee", isResourceEmployee);
            dataMap.put("brandPic",combo.complete.getContent().getImageData());
            dataMap.put("imgDesc", combo.complete.getContent().getImageDescription());
            dataMap.put("entries", combo.complete.getContent().getMetaDataAsEntries());
            dataMap.put("brandContent", combo.complete.getContent().getContent());
            dataMap.put("brandId", id);
            dataMap.put("brandName", combo.complete.getMetadata().getNames().getFirst());
            dataMap.put("falsehoodCountTable", combo.table);

            dataMap.put("currentURI", request.uri().getPath());

            return ServerResponse.ok().render("Falsehood-by-brand", dataMap);
        });
    }

    public Mono<ServerResponse> welcomePage(ServerRequest request) {
        Mono<FrontendData<List<WelcomeService.Guideline>>> thData = this.prepareData();
        thData = thData.doOnNext((FrontendData<List<WelcomeService.Guideline>> frontendData) -> {
            frontendData.setData(welcomeService.getGuidelines());
        });

        return thData.flatMap((FrontendData<List<WelcomeService.Guideline>> data) -> {
            Optional<String> optionalAccount = request.queryParam("accountId");
            Map<String, Object> dataMap = getDataMap(data, optionalAccount.orElse(null));

            dataMap.put("guidelines", data.getData());


            dataMap.put("currentURI", request.uri().getPath());

            return ServerResponse.ok().render("Welcome", dataMap);

        });
    }
}

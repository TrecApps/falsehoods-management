package com.trecapps.falsehoods.controllers;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.annotation.Nullable;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.web.reactive.function.server.ServerRequest;

import com.trecapps.falsehoods.models.FrontendData;
import com.trecauth.common.model.Account;
import com.trecauth.common.model.AccountList;
import com.trecauth.common.model.AccountType;
import com.trecauth.common.model.TrecauthAuthentication;
import com.trecauth.common.model.UserAccount;

import lombok.Data;
import reactor.core.publisher.Mono;

public class BaseRouter {

    @Data
    static class StyleSpec {

    }

    <T> Mono<FrontendData<T>> prepareData(){
        return ReactiveSecurityContextHolder.getContext()
                .map((SecurityContext context) -> {
                    FrontendData<T> data = new FrontendData<>();
                    if(context.getAuthentication() instanceof TrecauthAuthentication trecAuthentication){
                        data.setAccountList(trecAuthentication.getList());
                    }
                    return data;
                });
    }

    String getPathVariable(String name, ServerRequest request){
        try{
            return request.pathVariable(name);
        } catch(IllegalArgumentException ignore){
            return null;
        }
    }

    String getElementStyleAsLinkedHashMap(Object style){
        try{
            LinkedHashMap<?, ?> stylesMap = (LinkedHashMap<?, ?>) style;
            Boolean useDark = (Boolean) stylesMap.get("useDark");
            String styleStr = stylesMap.get("style").toString();

            if(useDark != null && useDark)
                styleStr = "dark-" + styleStr;
            return styleStr;
        } catch(Exception ignore){
            return null;
        }
    }

    String getElementStyle(String defaultStyle, Object style){
        try{
            String ret = getElementStyleAsLinkedHashMap(style);
            if(ret != null) return "element-container-" + ret;


            Class<?> styleClass = style.getClass();
            Field field = styleClass.getField("useDark");
            field.setAccessible(true);
            boolean useDark = field.getBoolean(style);
            field = styleClass.getField("style");
            String styleStr = field.get(style).toString();
            ret = "element-container";
            if(useDark)
                ret = ret + "-dark";
            return ret + "-" + styleStr;
        } catch (NoSuchFieldException | IllegalAccessException | NullPointerException e) {
            return defaultStyle;
        }
    }

    /**
     * Adds the active Account's id ("accountId") and the Accounts the user may switch between ("ownedAccounts")
     */
    void prepAccounts(Map<String, Object> dataMap, AccountList list, @Nullable String accountId){
        Account current = list == null ? null : list.getCurrentAccount();
        boolean accountSet = false;
        if(accountId != null){
            for(Account a: list.getBrandAccounts()){
                AccountType accountType = a.getType();
                if(!(AccountType.BRAND.equals(accountType) || AccountType.USER.equals(accountType)))
                    continue;

                if(accountId.equals(a.getId().toString())){
                    dataMap.put("accountId", accountId);
                    accountSet = true;
                    break;
                }
            }
        }
        if(!accountSet)
            dataMap.put("accountId", current == null || current.getId() == null ? null : current.getId().toString());

        List<Account> owned = new ArrayList<>();
        if(list != null){
            if(list.getMainAccount() != null) owned.add(list.getMainAccount());
            for(Account account : list.getBrandAccounts()){
                if(account != null && owned.stream().noneMatch(a -> a.getId() != null && a.getId().equals(account.getId())))
                    owned.add(account);
            }
        }
        dataMap.put(
            "ownedAccounts",
             owned
             .stream()
             .filter((Account account) -> {
                AccountType accountType = account.getType();
                return AccountType.USER.equals(accountType) || AccountType.BRAND.equals(accountType);
             }).toList());
    }

    void prepStyles(Map<String, Object> dataMap, AccountList list){
        String elementStyle = "element-container-default";

        // ToDo - get details of styles
        UserAccount user = list == null ? null : list.getMainUserAccount();
        if(user != null){
            Object stylesObject = user.getExtensions().get("styles");

            if(stylesObject instanceof Map<?,?> stylesMap){
                Object style = stylesMap.get("Falsehoods-Service");
                elementStyle = getElementStyle(elementStyle, style);
            }
        }

        // End ToDo

        dataMap.put("elementContainerSetting", elementStyle);
        dataMap.put("elementItemSetting", elementStyle.replace("container", "item"));
    }




}

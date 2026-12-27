package com.social.bookshare.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.social.bookshare.domain.ShareType;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record BookLocationResponse(String type,Long userBookId,String owner,String label,ShareType shareType,
        Integer loanPeriodDays,int distanceMinKm,int distanceMaxKm,@JsonProperty("is_highlight") boolean highlight,
        com.social.bookshare.domain.HandoffPlace handoffPlace,String libraryCode,String address,Double lat,Double lon,String homepage,String phone) {
    public static BookLocationResponse coarse(String type,Long id,String owner,String label,ShareType shareType,Integer days,double distance,double reference) {
        int min=(int)Math.floor(distance);
        return new BookLocationResponse(type,id,owner,label,shareType,days,min,min+1,min+1<=reference,null,null,null,null,null,null,null);
    }
    public static BookLocationResponse privateHandoff(Long id,String owner,ShareType type,Integer days,double distance,double reference,com.social.bookshare.domain.HandoffPlace place) {
        int min=(int)Math.floor(distance);
        return new BookLocationResponse("PRIVATE",id,owner,null,type,days,min,min+1,min+1<=reference,place,null,null,null,null,null,null);
    }
    public static BookLocationResponse library(String code,String name,String address,double lat,double lon,String homepage,String phone,double distance,double reference) {
        int min=(int)Math.floor(distance);
        return new BookLocationResponse("LIBRARY",null,null,name,null,null,min,min+1,min+1<=reference,null,code,address,lat,lon,homepage,phone);
    }
}

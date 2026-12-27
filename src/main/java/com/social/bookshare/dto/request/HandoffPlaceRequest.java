package com.social.bookshare.dto.request;

import com.social.bookshare.domain.HandoffPlace;
import jakarta.validation.constraints.*;

@com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown=true)
public record HandoffPlaceRequest(@NotNull HandoffPlace.Visibility visibility,@NotBlank @Size(max=120) String label,
        @Size(max=500) String address,@NotNull Double lat,@NotNull Double lon,@Size(max=300) String availability) {
    public HandoffPlace toPrivateValue() { return HandoffPlace.of(HandoffPlace.Visibility.PUBLIC,label,address,lat,lon,null); }
    public HandoffPlace toValue() { return HandoffPlace.of(visibility,label,address,lat,lon,availability); }
}

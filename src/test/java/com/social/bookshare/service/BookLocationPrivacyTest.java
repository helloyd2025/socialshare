package com.social.bookshare.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.net.URI;
import java.util.List;
import com.social.bookshare.dto.response.*;
import com.social.bookshare.repository.BookRepository;
import com.social.bookshare.service.impl.BookServiceImpl;
import com.social.bookshare.utils.GeometryUtils;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

class BookLocationPrivacyTest {
    @Test void privateCoordinatesAndExactDistanceAreNeverSerializedOrUsedForHighlight() throws Exception {
        var first=BookLocationResponse.coarse("PRIVATE",1L,"owner",null,com.social.bookshare.domain.ShareType.RENT,14,0.1,0.5);
        var second=BookLocationResponse.coarse("PRIVATE",1L,"owner",null,com.social.bookshare.domain.ShareType.RENT,14,0.9,0.5);
        assertThat(first).isEqualTo(second); assertThat(first.highlight()).isFalse();
        String json=new tools.jackson.databind.ObjectMapper().writeValueAsString(first);
        assertThat(json).contains("distanceMinKm","distanceMaxKm").doesNotContain("address","lat","lon","label","\"distance\"");
    }
    @Test void libraryCoordinatesAndAddressArePublicAndDistanceUsesCorrectUnits() {
        var repository=mock(BookRepository.class); var external=mock(RestTemplate.class);
        var service=new BookServiceImpl(repository,new GeometryUtils(new org.locationtech.jts.geom.GeometryFactory()),external);
        org.springframework.test.util.ReflectionTestUtils.setField(service,"apiUrl","https://example.test");
        org.springframework.test.util.ReflectionTestUtils.setField(service,"authKey","fixture");
        var library=new LibraryByBookResponse.LibInfo(); library.setLibName("public library");
        library.setLatitude("37.01"); library.setLongitude("127"); library.setAddress("private-detail");
        var wrapped=new LibraryByBookResponse.Lib(); wrapped.setLib(library);
        var data=new LibraryByBookResponse.Response(); data.setLibs(List.of(wrapped));
        var response=new LibraryByBookResponse(); response.setResponse(data);
        when(repository.findPrivateBookLocationsWithDistance(anyString(),any(),anyInt())).thenReturn(List.of());
        when(external.getForObject(any(URI.class),eq(LibraryByBookResponse.class))).thenReturn(response);
        var result=service.getIntegratedBookLocations("9781234567897",37,127,1,1).getFirst();
        assertThat(result.distanceMinKm()).isEqualTo(1); assertThat(result.distanceMaxKm()).isEqualTo(2);
        assertThat(result.address()).isEqualTo("private-detail"); assertThat(result.lat()).isEqualTo(37.01); assertThat(result.lon()).isEqualTo(127);
        assertThat(result.type()).isEqualTo("LIBRARY"); assertThat(result.label()).isEqualTo("public library");
        assertThatIllegalArgumentException().isThrownBy(() -> service.getIntegratedBookLocations("isbn",Double.NaN,127,1,1));
        assertThatIllegalArgumentException().isThrownBy(() -> service.getIntegratedBookLocations("isbn",37,127,1,0));
    }
}

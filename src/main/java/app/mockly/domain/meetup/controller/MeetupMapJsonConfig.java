package app.mockly.domain.meetup.controller;

import app.mockly.domain.meetup.dto.request.GetMeetupMarkersRequest;
import app.mockly.domain.meetup.dto.request.SearchMeetupClustersRequest;
import com.fasterxml.jackson.databind.DeserializationFeature;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

@Configuration
class MeetupMapJsonConfig implements WebMvcConfigurer {
    @Override
    public void extendMessageConverters(List<HttpMessageConverter<?>> converters) {
        // Reject ambiguous location sources before the request is reduced to a JSON tree.
        for (var converter : converters) {
            if (converter instanceof MappingJackson2HttpMessageConverter json) {
                var strict = json.getObjectMapper().copy()
                        .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
                for (var type : List.of(GetMeetupMarkersRequest.class, SearchMeetupClustersRequest.class)) {
                    json.registerObjectMappersForType(type, mappings -> mappings.put(MediaType.APPLICATION_JSON, strict));
                }
            }
        }
    }
}

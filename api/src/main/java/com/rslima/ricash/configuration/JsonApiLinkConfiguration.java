package com.rslima.ricash.configuration;

import com.toedter.spring.hateoas.jsonapi.JsonApiConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.hateoas.IanaLinkRelations;

import java.util.Set;

/**
 * Has the JSON:API serializer write links as they were built. By default it
 * URL-encodes every href, but Spring HATEOAS has already encoded the values in
 * it, so a filter on "Sal ary" came out as {@code Sal%2520ary}. A link added
 * under another relation needs that relation listed here.
 */
@Configuration
public class JsonApiLinkConfiguration {

    @Bean
    public JsonApiConfiguration jsonApiConfiguration() {
        return new JsonApiConfiguration().withLinksNotUrlEncoded(Set.of(
                IanaLinkRelations.SELF,
                IanaLinkRelations.FIRST,
                IanaLinkRelations.LAST,
                IanaLinkRelations.NEXT,
                IanaLinkRelations.PREV));
    }
}

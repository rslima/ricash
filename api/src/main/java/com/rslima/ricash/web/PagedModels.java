package com.rslima.ricash.web;

import org.springframework.data.domain.Page;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.PagedModel;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.function.IntFunction;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;

/**
 * Builds the JSON:API paged response shared by every list endpoint: page
 * metadata plus self/first/last/next/prev links.
 */
@Component
public class PagedModels {

    /**
     * @param page the page of already-wrapped entity models
     * @param pageInvocation returns a {@code methodOn(...)} recorded invocation
     *        of the list endpoint for the given page number; used to build each
     *        navigation link, so path variables and remaining parameters stay
     *        exactly as the caller supplied them
     */
    public <T> PagedModel<EntityModel<T>> toPagedModel(
            Page<EntityModel<T>> page, IntFunction<Object> pageInvocation) {

        var pagedModel = PagedModel.of(
                page.getContent(),
                new PagedModel.PageMetadata(
                        page.getSize(),
                        page.getNumber(),
                        page.getTotalElements(),
                        page.getTotalPages()));

        pagedModel.add(link(pageInvocation.apply(page.getNumber())).withSelfRel());
        pagedModel.add(link(pageInvocation.apply(0)).withRel("first"));

        if (page.getTotalPages() > 0) {
            pagedModel.add(link(pageInvocation.apply(page.getTotalPages() - 1)).withRel("last"));
        }
        if (page.hasNext()) {
            pagedModel.add(link(pageInvocation.apply(page.getNumber() + 1)).withRel("next"));
        }
        if (page.hasPrevious()) {
            pagedModel.add(link(pageInvocation.apply(page.getNumber() - 1)).withRel("prev"));
        }

        return pagedModel;
    }

    /**
     * The link to one page: the invocation's concrete URI, which leaves out
     * every parameter the invocation left null. The builder's own link
     * ({@code withRel}) would add those as a URI template
     * ({@code ...&page[size]=20{&description,year,month}}) that a client
     * following it as-is requests with the braces in it.
     * <p>
     * The builder encodes parameter values but not their names, so the
     * brackets of {@code page[number]} are encoded here; nothing encodes the
     * link again after this (see {@code JsonApiLinkConfiguration}).
     */
    private static Link link(Object invocation) {
        var uri = linkTo(invocation).toUriComponentsBuilder();
        var encodedParams = new LinkedMultiValueMap<String, String>();
        uri.build().getQueryParams().forEach((name, encodedValues) ->
                encodedParams.put(UriUtils.encodeQueryParam(name, StandardCharsets.UTF_8), encodedValues));
        return Link.of(uri.replaceQueryParams(encodedParams).build().toUriString());
    }
}

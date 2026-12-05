package com.example.bankcards.dto;

import java.util.List;

/**
 * One page of a list, in a form of its own, so the JSON does not follow Spring Data's classes.
 *
 * @param content the items of the page, in the order asked for
 * @param page where the page lies in the whole list
 */
public record PageResponse<T>(List<T> content, PageMetadataResponse page) {}

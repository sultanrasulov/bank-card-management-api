package com.example.bankcards.dto;

/**
 * Where a page lies in its list.
 *
 * @param number the page's number, from 0
 * @param size the most items a page holds
 * @param totalElements the items of the whole list
 * @param totalPages the pages of the whole list
 */
public record PageMetadataResponse(int number, int size, long totalElements, int totalPages) {}

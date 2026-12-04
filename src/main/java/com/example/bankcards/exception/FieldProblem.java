package com.example.bankcards.exception;

/**
 * One broken field of a request, as an entry of {@code errors}.
 *
 * @param field the field's name, as the client sent it
 * @param code the code of the broken rule
 * @param detail the rule, for people; never the value
 */
record FieldProblem(String field, String code, String detail) {}

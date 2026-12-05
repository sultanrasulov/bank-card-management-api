/**
 * Application services: each public method is one use case and one transaction, which reads the
 * clock once, loads through the repositories, calls the domain and saves.
 */
@NullMarked
package com.example.bankcards.service;

import org.jspecify.annotations.NullMarked;

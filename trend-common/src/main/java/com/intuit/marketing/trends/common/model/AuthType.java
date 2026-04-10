package com.intuit.marketing.trends.common.model;

/**
 * Authentication types supported for crawl sources.
 *
 * NONE           — No auth needed (public pages, blogs)
 * BEARER_TOKEN   — Authorization: Bearer <token> header (X/Twitter API, most REST APIs)
 * QUERY_PARAM    — Token appended as URL query param ?access_token=<token> (Meta Graph API)
 * CUSTOM_HEADER  — Token sent in a custom header specified by authHeaderName (e.g. X-API-Key)
 */
public enum AuthType {
    NONE,
    BEARER_TOKEN,
    QUERY_PARAM,
    CUSTOM_HEADER
}

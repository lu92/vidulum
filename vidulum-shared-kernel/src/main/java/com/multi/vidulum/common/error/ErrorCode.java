package com.multi.vidulum.common.error;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // Auth
    AUTH_VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "Request validation failed"),
    AUTH_EMAIL_TAKEN(HttpStatus.CONFLICT, "Email is already registered"),
    AUTH_USERNAME_TAKEN(HttpStatus.CONFLICT, "Username is already taken"),
    AUTH_INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Invalid username or password"),
    AUTH_TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "Token has expired"),
    AUTH_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "Token is invalid"),
    AUTH_ACCESS_DENIED(HttpStatus.FORBIDDEN, "Access denied"),
    AUTH_TOKEN_NOT_FOUND(HttpStatus.NOT_FOUND, "Token not found"),
    AUTH_TOKEN_REVOKED(HttpStatus.UNAUTHORIZED, "Token has been revoked"),
    AUTH_REFRESH_TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "Refresh token expired"),
    AUTH_MISSING_TOKEN(HttpStatus.BAD_REQUEST, "Authorization header is missing or invalid"),

    // Validation
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "Request validation failed"),
    VALIDATION_INVALID_JSON(HttpStatus.BAD_REQUEST, "Invalid JSON format"),
    INVALID_USER_ID_FORMAT(HttpStatus.BAD_REQUEST, "Invalid User ID format. Expected: UXXXXXXXX"),
    INVALID_CASHFLOW_ID_FORMAT(HttpStatus.BAD_REQUEST, "Invalid CashFlow ID format. Expected: CFXXXXXXXX"),
    INVALID_CASHCHANGE_ID_FORMAT(HttpStatus.BAD_REQUEST, "Invalid CashChange ID format. Expected: CCXXXXXXXXXX"),

    // CashFlow - Resources
    CASHFLOW_NOT_FOUND(HttpStatus.NOT_FOUND, "CashFlow not found"),
    CASHCHANGE_NOT_FOUND(HttpStatus.NOT_FOUND, "CashChange not found"),
    CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "Category not found"),
    BUDGETING_NOT_FOUND(HttpStatus.NOT_FOUND, "Budgeting not found"),

    // CashFlow - Conflicts
    CASHFLOW_ACCESS_DENIED(HttpStatus.FORBIDDEN, "Access to CashFlow denied"),
    CASHFLOW_BALANCE_MISMATCH(HttpStatus.CONFLICT, "Balance mismatch during attestation"),
    CASHFLOW_CURRENCY_MISMATCH(HttpStatus.BAD_REQUEST, "Money in a different currency than the CashFlow"),
    CASHFLOW_NAME_ALREADY_EXISTS(HttpStatus.CONFLICT, "CashFlow with this name already exists"),
    CATEGORY_ALREADY_EXISTS(HttpStatus.CONFLICT, "Category already exists"),
    CONCURRENT_MODIFICATION(HttpStatus.CONFLICT, "Someone else changed this at the same time; read it again and retry"),
    BUDGETING_ALREADY_EXISTS(HttpStatus.CONFLICT, "Budgeting already exists"),
    CATEGORY_UNARCHIVE_CONFLICT(HttpStatus.CONFLICT, "Cannot unarchive - active category exists"),

    // CashFlow - Invalid State
    CASHFLOW_INVALID_STATE(HttpStatus.BAD_REQUEST, "Operation not allowed in current state"),
    CASHFLOW_OPERATION_NOT_ALLOWED_IN_SETUP(HttpStatus.BAD_REQUEST, "Operation not allowed in SETUP mode"),
    CASHFLOW_IMPORT_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "Import only allowed in SETUP mode"),
    CASHFLOW_ATTESTATION_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "Attestation only allowed in SETUP mode"),
    CASHFLOW_ROLLBACK_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "Rollback only allowed in SETUP mode"),
    CASHFLOW_CLOSED(HttpStatus.BAD_REQUEST, "CashFlow is closed and read-only"),
    IMPORT_TO_FORECASTED_MONTH_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "Cannot import to FORECASTED month"),
    CASHCHANGE_NOT_PENDING(HttpStatus.BAD_REQUEST, "CashChange is not in PENDING status"),

    // CashFlow - Date Validation
    PAID_DATE_IN_FUTURE(HttpStatus.BAD_REQUEST, "Paid date cannot be in the future"),
    PAID_DATE_OUTSIDE_ACTIVE_PERIOD(HttpStatus.BAD_REQUEST, "Paid date must be in active period"),
    START_PERIOD_IN_FUTURE(HttpStatus.BAD_REQUEST, "Start period cannot be in the future"),
    IMPORT_DATE_IN_FUTURE(HttpStatus.BAD_REQUEST, "Import date cannot be in the future"),
    IMPORT_DATE_BEFORE_START(HttpStatus.BAD_REQUEST, "Import date before start period"),
    IMPORT_DATE_OUTSIDE_SETUP_PERIOD(HttpStatus.BAD_REQUEST, "Import date outside setup period"),
    DUE_DATE_OUTSIDE_ALLOWED_RANGE(HttpStatus.BAD_REQUEST, "Due date outside allowed range"),

    // CashFlow - Categories
    CATEGORY_IS_ARCHIVED(HttpStatus.BAD_REQUEST, "Category is archived"),
    CANNOT_ARCHIVE_SYSTEM_CATEGORY(HttpStatus.BAD_REQUEST, "Cannot archive system category"),
    CANNOT_MOVE_SYSTEM_CATEGORY(HttpStatus.BAD_REQUEST, "Cannot move system category"),
    CATEGORY_CIRCULAR_DEPENDENCY(HttpStatus.BAD_REQUEST, "Cannot move category to its own descendant"),
    CANNOT_CHANGE_CATEGORY_TYPE(HttpStatus.BAD_REQUEST, "Cannot move category between INFLOW and OUTFLOW"),
    CATEGORY_MOVE_TO_SAME_PARENT(HttpStatus.BAD_REQUEST, "Category is already under this parent"),

    // CashFlow - Bank Account Validation
    INVALID_BANK_ACCOUNT(HttpStatus.BAD_REQUEST, "Invalid bank account data"),

    // Bank Data Ingestion - Resources Not Found
    INGESTION_STAGING_NOT_FOUND(HttpStatus.NOT_FOUND, "Staging session not found"),
    INGESTION_IMPORT_JOB_NOT_FOUND(HttpStatus.NOT_FOUND, "Import job not found"),
    INGESTION_MAPPING_NOT_FOUND(HttpStatus.NOT_FOUND, "Category mapping not found"),

    // Bank Data Ingestion - Validation Errors
    INGESTION_UNMAPPED_CATEGORIES(HttpStatus.BAD_REQUEST, "Unmapped categories exist"),
    INGESTION_INVALID_CSV(HttpStatus.BAD_REQUEST, "Invalid CSV format"),
    INGESTION_SESSION_NOT_READY(HttpStatus.BAD_REQUEST, "Staging session not ready for import"),
    INGESTION_JOB_NOT_COMPLETED(HttpStatus.BAD_REQUEST, "Import job not completed"),
    INGESTION_ROLLBACK_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "Rollback not allowed for this import job"),

    // Bank Data Ingestion - Conflicts
    INGESTION_JOB_ALREADY_EXISTS(HttpStatus.CONFLICT, "Import job already exists for this staging session"),

    // Ingestion v2 - the conductor's session, steps and decisions.
    // Kept apart from the codes above: those belong to bank-data-ingestion and go when it does (X4).
    INGESTION_SESSION_NOT_FOUND(HttpStatus.NOT_FOUND, "Ingestion session not found"),
    INGESTION_SESSION_ALREADY_ACTIVE(HttpStatus.CONFLICT, "Another ingestion session for this cash flow is still running"),
    INGESTION_SESSION_EXPIRED(HttpStatus.GONE, "Ingestion session has expired"),
    INGESTION_STATEMENT_ACCOUNT_MISMATCH(HttpStatus.UNPROCESSABLE_ENTITY,
            "The statement belongs to a different bank account than this cash flow"),
    INGESTION_DECISION_NOT_FOUND(HttpStatus.NOT_FOUND, "Ingestion decision not found"),
    INGESTION_DECISION_CLOSED(HttpStatus.CONFLICT, "Ingestion decision has already been settled"),
    INGESTION_STEP_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "Ingestion step failed after all attempts"),
    INGESTION_COMPENSATION_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "Ingestion cannot be compensated any more"),
    INGESTION_PLAN_INVALID(HttpStatus.INTERNAL_SERVER_ERROR, "Category plan lists a child before its parent"),

    // CashFlow - Rollover
    CASHFLOW_ROLLOVER_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "Month rollover not allowed"),

    // Recurring Rules - Resources Not Found
    RECURRING_RULE_NOT_FOUND(HttpStatus.NOT_FOUND, "Recurring rule not found"),
    AMOUNT_CHANGE_NOT_FOUND(HttpStatus.NOT_FOUND, "Amount change not found"),

    // Recurring Rules - Validation Errors
    INVALID_RECURRING_RULE_ID_FORMAT(HttpStatus.BAD_REQUEST, "Invalid RecurringRule ID format. Expected: RRXXXXXXXX"),
    RECURRING_RULE_INVALID_DATE_RANGE(HttpStatus.BAD_REQUEST, "End date must be after start date"),
    RECURRING_RULE_CATEGORY_NOT_FOUND(HttpStatus.BAD_REQUEST, "Category not found in CashFlow"),
    RECURRING_RULE_INVALID_PATTERN(HttpStatus.BAD_REQUEST, "Invalid recurrence pattern configuration"),

    // Recurring Rules - Invalid State
    RECURRING_RULE_INVALID_STATE(HttpStatus.CONFLICT, "Operation not allowed in current rule status"),

    // Recurring Rules - Dashboard/Query Parameters
    RECURRING_RULE_INVALID_PARAMETER(HttpStatus.BAD_REQUEST, "Invalid query parameter value"),
    RECURRING_RULE_MISSING_CASHFLOW_ID(HttpStatus.BAD_REQUEST, "cashFlowId parameter is required"),

    // Recurring Rules - Communication Errors
    RECURRING_RULE_CASHFLOW_COMMUNICATION_ERROR(HttpStatus.SERVICE_UNAVAILABLE, "Failed to communicate with CashFlow service"),

    // Internal
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred"),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "Resource not found"),

    // ============ AI Bank CSV Adapter ============

    // Validation Errors (400)
    AI_ADAPTER_EMPTY_FILE(HttpStatus.BAD_REQUEST, "Uploaded file is empty"),
    AI_ADAPTER_FILE_TOO_LARGE(HttpStatus.BAD_REQUEST, "File exceeds maximum size limit"),
    AI_ADAPTER_INVALID_FILE_TYPE(HttpStatus.BAD_REQUEST, "Invalid file type. Expected CSV"),
    AI_ADAPTER_UNRECOGNIZED_FORMAT(HttpStatus.BAD_REQUEST, "AI could not recognize bank CSV format"),
    AI_ADAPTER_INVALID_TRANSFORMATION_ID(HttpStatus.BAD_REQUEST, "Invalid transformation ID format"),

    // Resources Not Found (404)
    AI_ADAPTER_TRANSFORMATION_NOT_FOUND(HttpStatus.NOT_FOUND, "Transformation not found"),

    // Conflicts (409)
    AI_ADAPTER_DUPLICATE_FILE(HttpStatus.CONFLICT, "This file has already been processed"),
    AI_ADAPTER_ALREADY_IMPORTED(HttpStatus.CONFLICT, "This transformation has already been imported"),

    // External Service Errors (502/503/429)
    AI_ADAPTER_AI_SERVICE_ERROR(HttpStatus.BAD_GATEWAY, "AI service returned an error"),
    AI_ADAPTER_AI_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "AI service is temporarily unavailable"),
    AI_ADAPTER_RATE_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "AI API rate limit exceeded"),
    AI_ADAPTER_INGESTION_SERVICE_ERROR(HttpStatus.BAD_GATEWAY, "Bank data ingestion service returned an error"),

    // ============ User Financial Profile (Owned Bank Accounts) ============
    OWNED_ACCOUNT_INVALID_IBAN(HttpStatus.BAD_REQUEST, "Invalid IBAN format"),
    OWNED_ACCOUNT_INVALID_CURRENCY(HttpStatus.BAD_REQUEST, "Unknown currency code"),
    OWNED_ACCOUNT_ALREADY_EXISTS(HttpStatus.CONFLICT, "Bank account already in user's profile"),
    OWNED_ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND, "Bank account not found in profile"),
    OWNED_ACCOUNT_PROFILE_NOT_FOUND(HttpStatus.NOT_FOUND, "User financial profile not found"),
    OWNED_ACCOUNT_CASHFLOW_LINKED(HttpStatus.UNPROCESSABLE_ENTITY, "Cannot remove account linked to active CashFlow"),

    // ============ Exchange Connection ============
    EXCHANGE_CONNECTION_NOT_FOUND(HttpStatus.NOT_FOUND, "Exchange connection not found"),
    EXCHANGE_ACCOUNT_ALREADY_CONNECTED(HttpStatus.CONFLICT, "Exchange account is already connected"),
    EXCHANGE_CONNECTION_INVALID_TRANSITION(HttpStatus.CONFLICT, "Operation not allowed in current connection status"),
    EXCHANGE_KEY_PERMISSIONS_NOT_REPORTED(HttpStatus.BAD_REQUEST, "API key permissions were not reported"),
    EXCHANGE_KEY_PERMISSIONS_TOO_BROAD(HttpStatus.UNPROCESSABLE_ENTITY, "API key must be read-only"),
    EXCHANGE_NOT_SUPPORTED(HttpStatus.BAD_REQUEST, "Exchange is not supported"),
    EXCHANGE_REGION_UNKNOWN(HttpStatus.BAD_REQUEST, "Region is not served by this exchange"),

    // ============ Wealth (portfolio, trading, quotations) ============
    BROKER_NOT_FOUND(HttpStatus.NOT_FOUND, "Broker not found"),
    QUOTE_NOT_FOUND(HttpStatus.NOT_FOUND, "Quote not found for symbol"),
    ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "Order not found"),

    // ============ Portfolio specification ============
    PORTFOLIO_NOT_FOUND(HttpStatus.NOT_FOUND, "Portfolio not found"),

    // Refusals a portfolio makes about itself (task G6). They were RuntimeExceptions, so every one
    // of them reached the client as 500 - indistinguishable from the backend falling over, and
    // impossible to act on: "you do not hold that" and "we crashed" deserve different answers.
    PORTFOLIO_ASSET_NOT_FOUND(HttpStatus.NOT_FOUND, "The portfolio does not hold that position"),
    PORTFOLIO_INSUFFICIENT_BALANCE(HttpStatus.UNPROCESSABLE_ENTITY, "Not enough of it is available"),
    PORTFOLIO_NOT_OPENED(HttpStatus.CONFLICT, "The portfolio is not open"),
    PORTFOLIO_CANNOT_UNLOCK(HttpStatus.UNPROCESSABLE_ENTITY, "Those units cannot be released"),
    PORTFOLIO_AMBIGUOUS_ASSET(HttpStatus.UNPROCESSABLE_ENTITY, "The ticker is held in several positions - say which"),
    PORTFOLIO_DUPLICATE_POSITION(HttpStatus.CONFLICT, "That position is already held"),
    PORTFOLIO_SPEC_NOT_FOUND(HttpStatus.NOT_FOUND, "Portfolio specification not found"),
    PORTFOLIO_SPEC_NOTHING_TO_SYNCHRONISE(HttpStatus.CONFLICT, "Snapshot matches the known state"),
    PORTFOLIO_SPEC_INVALID_TRANSITION(HttpStatus.CONFLICT, "Operation not allowed in current specification status"),
    PORTFOLIO_SPEC_ANSWER_NOT_APPLICABLE(HttpStatus.UNPROCESSABLE_ENTITY, "Answer does not match anything the specification asks"),
    PORTFOLIO_SPEC_UNANSWERED(HttpStatus.CONFLICT, "Specification still has unanswered questions"),
    PORTFOLIO_SPEC_SNAPSHOT_CHANGED(HttpStatus.CONFLICT, "Exchange state changed since the specification was built"),
    PORTFOLIO_SPEC_SNAPSHOT_EXPIRED(HttpStatus.CONFLICT, "The reading this specification is anchored to has aged out"),
    PORTFOLIO_SYNCHRONISATION_IMPOSSIBLE(HttpStatus.CONFLICT, "Synchronisation would take a position below zero"),
    PORTFOLIO_SPEC_ALREADY_APPLIED(HttpStatus.CONFLICT, "This specification has already been applied"),
    PORTFOLIO_SPEC_CONNECTION_MISMATCH(HttpStatus.CONFLICT, "Confirmation contradicts the exchange connection");

    private final HttpStatus httpStatus;
    private final String defaultMessage;
}

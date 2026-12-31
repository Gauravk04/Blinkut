export const BRAND = 'blinkut';
export const ETA_MINUTES = 9;
export const API_BASE_URL: string = import.meta.env.VITE_API_BASE_URL ?? 'http://localhost:8080/api/v1';
export const USE_MOCKS: boolean = JSON.parse(import.meta.env.VITE_USE_MOCKS ?? 'true') === true;
export const DEFAULT_ADDRESS_ID: string = import.meta.env.VITE_DEFAULT_ADDRESS_ID ?? 'default';
export const REQUEST_TIMEOUT_MS = 8000;
export const TOAST_MS = 3200;
export const PINCODE_LENGTH = 6;

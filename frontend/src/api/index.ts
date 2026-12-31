import { USE_MOCKS } from '../config';
import { httpApi } from './client';
import { mockApi } from './mocks';

export const api = USE_MOCKS ? mockApi : httpApi;
export * from './types';

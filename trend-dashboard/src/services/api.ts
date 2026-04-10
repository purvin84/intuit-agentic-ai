import axios from 'axios';
import type { Source, SourceCreateRequest, Trend, MarketingInsight } from '../types';

const api = axios.create({
  baseURL: '/api/v1',
  headers: { 'Content-Type': 'application/json' },
});

// Trends API
export const getTopTrends = (limit = 20) =>
  api.get<Trend[]>(`/trends/top?limit=${limit}`).then(r => r.data);

export const getFreshTrends = (days = 3) =>
  api.get<Trend[]>(`/trends/fresh?days=${days}`).then(r => r.data);

export const getTrendsByCategory = (category: string) =>
  api.get<Trend[]>(`/trends/category/${category}`).then(r => r.data);

export const getTrendByTopic = (topic: string) =>
  api.get<Trend>(`/trends/${encodeURIComponent(topic)}`).then(r => r.data);

export const getAllTrends = () =>
  api.get<Trend[]>('/trends').then(r => r.data);

// Insights API
export const getInsights = () =>
  api.get<MarketingInsight[]>('/insights').then(r => r.data);

export const getInsightsForTopic = (topic: string) =>
  api.get<MarketingInsight[]>(`/insights/topic/${encodeURIComponent(topic)}`).then(r => r.data);

// Sources API
export const getAllSources = () =>
  api.get<Source[]>('/sources').then(r => r.data);

export const createSource = (source: SourceCreateRequest) =>
  api.post<Source>('/sources', source).then(r => r.data);

export const updateSource = (endpoint: string, updates: Partial<SourceCreateRequest>) =>
  api.put<Source>(`/sources/${encodeURIComponent(endpoint)}`, updates).then(r => r.data);

export const deleteSource = (endpoint: string) =>
  api.delete(`/sources/${encodeURIComponent(endpoint)}`);

export const toggleSource = (endpoint: string, enabled: boolean) =>
  api.patch<Source>(`/sources/${encodeURIComponent(endpoint)}/toggle`, { enabled }).then(r => r.data);

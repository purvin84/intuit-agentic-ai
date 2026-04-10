export type AuthType = 'NONE' | 'BEARER_TOKEN' | 'QUERY_PARAM' | 'CUSTOM_HEADER';

export interface Source {
  endpoint: string;
  lastCrawled?: string;
  crawlFrequencyMinutes: number;
  enabled: boolean;
  category?: string;
  name?: string;
  createdAt?: string;
  updatedAt?: string;
  // Auth fields — authSecretId is always masked ("****") in API responses
  authType?: AuthType;
  authSecretId?: string;   // Masked in responses, never the real value
  authHeaderName?: string; // For CUSTOM_HEADER type
  authParamName?: string;  // For QUERY_PARAM type
}

// Used when creating/updating a source — authToken is sent to the API
// but never returned (stored in Secrets Manager)
export interface SourceCreateRequest {
  endpoint: string;
  name?: string;
  category?: string;
  crawlFrequencyMinutes?: number;
  enabled?: boolean;
  authType?: AuthType;
  authToken?: string;       // Raw token — sent once, never returned
  authHeaderName?: string;
  authParamName?: string;
}

export interface Trend {
  topic: string;
  earliestTimestamp: string;
  latestTimestamp: string;
  popularityScore: number;
  category: string;
  sourceUrls: string[];
  summary: string;
  relatedTopics: string[];
  createdAt: string;
  updatedAt: string;
}

export interface MailchimpIntegration {
  suggestedSubjectLine: string;
  suggestedContentTheme: string;
  suggestedTags: string[];
  targetAudience: string;
  bestSendTime: string;
}

export interface MarketingInsight {
  id: string;
  title: string;
  description: string;
  actionableAdvice: string;
  relevanceScore: number;
  relatedTrends: string[];
  category: string;
  generatedAt: string;
  mailchimpIntegration?: MailchimpIntegration;
}

export type TrendCategory =
  | 'email_marketing'
  | 'social_media'
  | 'content_marketing'
  | 'seo'
  | 'ai_marketing'
  | 'ecommerce'
  | 'branding'
  | 'analytics'
  | 'influencer_marketing'
  | 'video_marketing';

export const CATEGORY_LABELS: Record<string, string> = {
  email_marketing: 'Email Marketing',
  social_media: 'Social Media',
  content_marketing: 'Content Marketing',
  seo: 'SEO',
  ai_marketing: 'AI Marketing',
  ecommerce: 'E-Commerce',
  branding: 'Branding',
  analytics: 'Analytics',
  influencer_marketing: 'Influencer Marketing',
  video_marketing: 'Video Marketing',
};

export const CATEGORY_COLORS: Record<string, string> = {
  email_marketing: '#FFE01B',
  social_media: '#1DA1F2',
  content_marketing: '#FF6B6B',
  seo: '#51CF66',
  ai_marketing: '#845EF7',
  ecommerce: '#FF922B',
  branding: '#F06595',
  analytics: '#339AF0',
  influencer_marketing: '#20C997',
  video_marketing: '#F03E3E',
};

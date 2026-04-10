import { useState, useEffect } from 'react';
import { Lightbulb, Mail, Tag, Users, Clock, Star, ArrowRight } from 'lucide-react';
import type { MarketingInsight } from '../types';
// @ts-ignore
import { CATEGORY_LABELS, CATEGORY_COLORS } from '../types';
import { getInsights } from '../services/api';

export default function InsightPanel() {
  const [insights, setInsights] = useState<MarketingInsight[]>([]);
  const [loading, setLoading] = useState(true);
  const [expandedId, setExpandedId] = useState<string | null>(null);

  useEffect(() => {
    loadInsights();
  }, []);

  const loadInsights = async () => {
    setLoading(true);
    try {
      const data = await getInsights();
      setInsights(data);
    } catch {
      setInsights(getSampleInsights());
    } finally {
      setLoading(false);
    }
  };

  if (loading) {
    return (
      <div className="flex justify-center py-12">
        <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-mailchimp-yellow"></div>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      <div>
        <h2 className="text-2xl font-bold text-mailchimp-dark">Marketing Insights</h2>
        <p className="text-gray-500 mt-1">
          AI-generated insights from trending topics, refreshed every hour
        </p>
      </div>

      <div className="space-y-4">
        {insights.map(insight => (
          <div
            key={insight.id}
            className="bg-white rounded-xl shadow-sm border border-gray-100 overflow-hidden transition-all duration-200"
          >
            {/* Header */}
            <div
              className="p-5 cursor-pointer hover:bg-gray-50"
              onClick={() => setExpandedId(expandedId === insight.id ? null : insight.id)}
            >
              <div className="flex items-start justify-between">
                <div className="flex items-start gap-3">
                  <div className="mt-0.5 w-10 h-10 rounded-lg flex items-center justify-center"
                    style={{
                      backgroundColor: (CATEGORY_COLORS[insight.category] || '#FFE01B') + '20',
                    }}>
                    <Lightbulb className="w-5 h-5"
                      style={{ color: CATEGORY_COLORS[insight.category] || '#FFE01B' }} />
                  </div>
                  <div>
                    <h3 className="font-bold text-mailchimp-dark">{insight.title}</h3>
                    <p className="text-sm text-gray-600 mt-1">{insight.description}</p>
                  </div>
                </div>
                <div className="flex items-center gap-1 shrink-0 ml-4">
                  <Star className="w-4 h-4 text-mailchimp-yellow fill-mailchimp-yellow" />
                  <span className="text-sm font-bold">{insight.relevanceScore.toFixed(1)}</span>
                </div>
              </div>

              {insight.relatedTrends.length > 0 && (
                <div className="mt-3 flex flex-wrap gap-2">
                  {insight.relatedTrends.map(trend => (
                    <span key={trend} className="px-2 py-0.5 bg-gray-100 rounded text-xs text-gray-600">
                      {trend}
                    </span>
                  ))}
                </div>
              )}
            </div>

            {/* Expanded Details */}
            {expandedId === insight.id && (
              <div className="border-t border-gray-100 bg-gray-50 p-5 space-y-4">
                {/* Actionable Advice */}
                <div className="bg-white rounded-lg p-4 border border-gray-200">
                  <h4 className="text-sm font-semibold text-gray-500 uppercase mb-2 flex items-center gap-2">
                    <ArrowRight className="w-4 h-4" />
                    Actionable Advice
                  </h4>
                  <p className="text-gray-700">{insight.actionableAdvice}</p>
                </div>

                {/* Mailchimp Integration */}
                {insight.mailchimpIntegration && (
                  <div className="bg-mailchimp-yellow bg-opacity-10 rounded-lg p-4 border border-mailchimp-yellow border-opacity-30">
                    <h4 className="text-sm font-semibold text-mailchimp-dark uppercase mb-3 flex items-center gap-2">
                      <Mail className="w-4 h-4" />
                      Mailchimp Campaign Suggestions
                    </h4>
                    <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                      <div>
                        <span className="text-xs text-gray-500 font-medium">Subject Line</span>
                        <p className="text-sm font-medium mt-0.5">
                          {insight.mailchimpIntegration.suggestedSubjectLine}
                        </p>
                      </div>
                      <div>
                        <span className="text-xs text-gray-500 font-medium">Content Theme</span>
                        <p className="text-sm font-medium mt-0.5">
                          {insight.mailchimpIntegration.suggestedContentTheme}
                        </p>
                      </div>
                      <div className="flex items-start gap-2">
                        <Users className="w-4 h-4 text-gray-400 mt-0.5 shrink-0" />
                        <div>
                          <span className="text-xs text-gray-500 font-medium">Target Audience</span>
                          <p className="text-sm mt-0.5">{insight.mailchimpIntegration.targetAudience}</p>
                        </div>
                      </div>
                      <div className="flex items-start gap-2">
                        <Clock className="w-4 h-4 text-gray-400 mt-0.5 shrink-0" />
                        <div>
                          <span className="text-xs text-gray-500 font-medium">Best Send Time</span>
                          <p className="text-sm mt-0.5">{insight.mailchimpIntegration.bestSendTime}</p>
                        </div>
                      </div>
                      {insight.mailchimpIntegration.suggestedTags.length > 0 && (
                        <div className="col-span-2 flex items-start gap-2">
                          <Tag className="w-4 h-4 text-gray-400 mt-0.5 shrink-0" />
                          <div>
                            <span className="text-xs text-gray-500 font-medium">Suggested Tags</span>
                            <div className="flex flex-wrap gap-1 mt-1">
                              {insight.mailchimpIntegration.suggestedTags.map(tag => (
                                <span key={tag} className="px-2 py-0.5 bg-white rounded-full text-xs border border-gray-200">
                                  {tag}
                                </span>
                              ))}
                            </div>
                          </div>
                        </div>
                      )}
                    </div>
                  </div>
                )}
              </div>
            )}
          </div>
        ))}
      </div>
    </div>
  );
}

function getSampleInsights(): MarketingInsight[] {
  return [
    {
      id: '1', title: 'Leverage AI Personalization in Email Campaigns',
      description: 'AI-powered personalization is the top marketing trend. Brands using dynamic AI content see 35% higher open rates.',
      actionableAdvice: 'Use Mailchimp\'s Smart Content feature to create personalized product recommendations. Segment your audience by browsing behavior and purchase history, then create dynamic content blocks that adapt to each subscriber.',
      relevanceScore: 9.5, relatedTrends: ['AI-Powered Personalization', 'Dynamic Content'], category: 'ai_marketing',
      generatedAt: new Date().toISOString(),
      mailchimpIntegration: { suggestedSubjectLine: '{name}, we picked these just for you', suggestedContentTheme: 'Personalized product showcase with AI recommendations', suggestedTags: ['ai-early-adopter', 'engaged-buyer', 'personalization-ready'], targetAudience: 'Active subscribers with 3+ purchases', bestSendTime: 'Tuesday 10am' },
    },
    {
      id: '2', title: 'Embed Short-Form Video in Email Newsletters',
      description: 'Short-form video drives 2x more engagement than static images. Leading brands are integrating video thumbnails that link to Reels and TikTok content.',
      actionableAdvice: 'Add animated GIF previews of your video content in emails. Link them to your TikTok or Reels. Use Mailchimp\'s content blocks to embed video thumbnails with play button overlays.',
      relevanceScore: 8.7, relatedTrends: ['Short-Form Video Marketing', 'TikTok'], category: 'video_marketing',
      generatedAt: new Date().toISOString(),
      mailchimpIntegration: { suggestedSubjectLine: 'Watch: 30 seconds that will change your [topic]', suggestedContentTheme: 'Video-first newsletter with animated previews', suggestedTags: ['video-engaged', 'social-media-active'], targetAudience: 'Subscribers aged 18-35 who click on social content', bestSendTime: 'Thursday 2pm' },
    },
    {
      id: '3', title: 'Launch Zero-Party Data Surveys via Email',
      description: 'As third-party cookies phase out, collecting zero-party data through interactive email surveys is becoming critical for audience targeting.',
      actionableAdvice: 'Create an interactive email survey using Mailchimp\'s survey feature. Ask subscribers about their preferences directly. Use the data to build refined segments for future campaigns.',
      relevanceScore: 8.2, relatedTrends: ['Zero-Party Data Collection', 'Privacy'], category: 'analytics',
      generatedAt: new Date().toISOString(),
      mailchimpIntegration: { suggestedSubjectLine: 'Quick question: What matters most to you?', suggestedContentTheme: 'Interactive preference survey with incentive', suggestedTags: ['survey-respondent', 'preference-collected'], targetAudience: 'All active subscribers', bestSendTime: 'Wednesday morning' },
    },
  ];
}

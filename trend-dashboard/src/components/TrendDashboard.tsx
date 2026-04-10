import { useState, useEffect } from 'react';
import { TrendingUp, Clock, ExternalLink, Filter, Lightbulb, Mail, Tag, Users, Star, Loader2 } from 'lucide-react';
import {
  BarChart, Bar, XAxis, YAxis, CartesianGrid, Tooltip, ResponsiveContainer,
  PieChart, Pie, Cell, Legend,
} from 'recharts';
import type { Trend, MarketingInsight } from '../types';
import { CATEGORY_LABELS, CATEGORY_COLORS } from '../types';
import { getTopTrends, getTrendsByCategory, getInsightsForTopic } from '../services/api';
import TrendCard from './TrendCard';

export default function TrendDashboard() {
  const [trends, setTrends] = useState<Trend[]>([]);
  const [loading, setLoading] = useState(true);
  const [selectedCategory, setSelectedCategory] = useState<string>('all');
  const [selectedTrend, setSelectedTrend] = useState<Trend | null>(null);
  const [topicInsights, setTopicInsights] = useState<MarketingInsight[]>([]);
  const [insightsLoading, setInsightsLoading] = useState(false);

  useEffect(() => {
    loadTrends();
  }, [selectedCategory]);

  // Reset insights when modal closes or trend changes
  useEffect(() => {
    setTopicInsights([]);
  }, [selectedTrend]);

  const loadTrends = async () => {
    setLoading(true);
    try {
      const data = selectedCategory === 'all'
        ? await getTopTrends(30)
        : await getTrendsByCategory(selectedCategory);
      setTrends(data);
    } catch {
      setTrends(getSampleTrends());
    } finally {
      setLoading(false);
    }
  };

  const loadTopicInsights = async (topic: string) => {
    setInsightsLoading(true);
    try {
      const data = await getInsightsForTopic(topic);
      setTopicInsights(data);
    } catch {
      setTopicInsights([]);
    } finally {
      setInsightsLoading(false);
    }
  };

  const categoryData = Object.entries(
    trends.reduce<Record<string, number>>((acc, t) => {
      const cat = t.category || 'general';
      acc[cat] = (acc[cat] || 0) + 1;
      return acc;
    }, {})
  ).map(([name, value]) => ({
    name: CATEGORY_LABELS[name] || name,
    value,
    color: CATEGORY_COLORS[name] || '#888',
  }));

  const topBarData = trends.slice(0, 10).map(t => ({
    name: t.topic.length > 20 ? t.topic.substring(0, 20) + '...' : t.topic,
    popularity: t.popularityScore,
    category: t.category,
  }));

  return (
    <div className="space-y-6">
      {/* Page Header */}
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-2xl font-bold text-mailchimp-dark">Trending Topics</h2>
          <p className="text-gray-500 mt-1">
            {trends.length} trends identified across marketing channels
          </p>
        </div>
        <div className="flex items-center gap-2">
          <Filter className="w-4 h-4 text-gray-500" />
          <select
            value={selectedCategory}
            onChange={e => setSelectedCategory(e.target.value)}
            className="border border-gray-300 rounded-lg px-3 py-2 text-sm bg-white focus:ring-2 focus:ring-mailchimp-yellow focus:border-transparent"
          >
            <option value="all">All Categories</option>
            {Object.entries(CATEGORY_LABELS).map(([key, label]) => (
              <option key={key} value={key}>{label}</option>
            ))}
          </select>
        </div>
      </div>

      {/* Charts Row */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-6">
        <div className="bg-white rounded-xl shadow-sm border border-gray-100 p-6">
          <h3 className="text-lg font-semibold mb-4 flex items-center gap-2">
            <TrendingUp className="w-5 h-5 text-mailchimp-yellow" />
            Top Trends by Popularity
          </h3>
          <ResponsiveContainer width="100%" height={300}>
            <BarChart data={topBarData} layout="vertical" margin={{ left: 20 }}>
              <CartesianGrid strokeDasharray="3 3" />
              <XAxis type="number" />
              <YAxis type="category" dataKey="name" width={150} fontSize={12} />
              <Tooltip />
              <Bar dataKey="popularity" fill="#FFE01B" radius={[0, 4, 4, 0]} />
            </BarChart>
          </ResponsiveContainer>
        </div>

        <div className="bg-white rounded-xl shadow-sm border border-gray-100 p-6">
          <h3 className="text-lg font-semibold mb-4 flex items-center gap-2">
            <Clock className="w-5 h-5 text-mailchimp-yellow" />
            Trends by Category
          </h3>
          <ResponsiveContainer width="100%" height={300}>
            <PieChart>
              <Pie data={categoryData} cx="50%" cy="50%" outerRadius={100} dataKey="value"
                label={({ name, percent }) => `${name} ${(percent * 100).toFixed(0)}%`}
                labelLine={false}>
                {categoryData.map((entry, index) => (
                  <Cell key={index} fill={entry.color} />
                ))}
              </Pie>
              <Tooltip />
              <Legend />
            </PieChart>
          </ResponsiveContainer>
        </div>
      </div>

      {/* Trend Cards Grid */}
      {loading ? (
        <div className="flex justify-center py-12">
          <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-mailchimp-yellow"></div>
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
          {trends.map(trend => (
            <TrendCard
              key={trend.topic}
              trend={trend}
              onClick={() => setSelectedTrend(trend)}
            />
          ))}
        </div>
      )}

      {/* Trend Detail Modal */}
      {selectedTrend && (
        <div
          className="fixed inset-0 bg-black bg-opacity-50 flex items-center justify-center z-50 p-4"
          onClick={() => setSelectedTrend(null)}
        >
          <div
            className="bg-white rounded-2xl shadow-xl max-w-3xl w-full max-h-[85vh] overflow-y-auto p-6"
            onClick={e => e.stopPropagation()}
          >
            <div className="flex items-start justify-between mb-4">
              <div>
                <h3 className="text-xl font-bold">{selectedTrend.topic}</h3>
                <span className="inline-block mt-1 px-3 py-1 rounded-full text-xs font-medium"
                  style={{
                    backgroundColor: CATEGORY_COLORS[selectedTrend.category] + '20',
                    color: CATEGORY_COLORS[selectedTrend.category],
                  }}>
                  {CATEGORY_LABELS[selectedTrend.category] || selectedTrend.category}
                </span>
              </div>
              <button
                onClick={() => setSelectedTrend(null)}
                className="text-gray-400 hover:text-gray-600 text-xl"
              >
                x
              </button>
            </div>

            <div className="space-y-4">
              <div>
                <h4 className="text-sm font-semibold text-gray-500 uppercase">Summary</h4>
                <p className="mt-1 text-gray-700">{selectedTrend.summary || 'No summary available'}</p>
              </div>

              <div className="grid grid-cols-2 gap-4">
                <div className="bg-gray-50 rounded-lg p-3">
                  <span className="text-sm text-gray-500">Popularity Score</span>
                  <p className="text-2xl font-bold text-mailchimp-dark">
                    {selectedTrend.popularityScore.toFixed(1)}
                  </p>
                </div>
                <div className="bg-gray-50 rounded-lg p-3">
                  <span className="text-sm text-gray-500">First Seen</span>
                  <p className="text-sm font-medium text-mailchimp-dark">
                    {selectedTrend.earliestTimestamp
                      ? new Date(selectedTrend.earliestTimestamp).toLocaleDateString()
                      : 'N/A'}
                  </p>
                </div>
              </div>

              {selectedTrend.relatedTopics?.length > 0 && (
                <div>
                  <h4 className="text-sm font-semibold text-gray-500 uppercase">Related Topics</h4>
                  <div className="mt-2 flex flex-wrap gap-2">
                    {selectedTrend.relatedTopics.map(topic => (
                      <span key={topic} className="px-3 py-1 bg-gray-100 rounded-full text-sm">
                        {topic}
                      </span>
                    ))}
                  </div>
                </div>
              )}

              {selectedTrend.sourceUrls?.length > 0 && (
                <div>
                  <h4 className="text-sm font-semibold text-gray-500 uppercase">Raw Data Sources</h4>
                  <ul className="mt-2 space-y-1">
                    {selectedTrend.sourceUrls.map(url => (
                      <li key={url} className="flex items-center gap-2 text-sm text-blue-600">
                        <ExternalLink className="w-3 h-3" />
                        <span className="truncate">{url}</span>
                      </li>
                    ))}
                  </ul>
                </div>
              )}

              {/* Generate Insights Button */}
              <div className="border-t border-gray-200 pt-4">
                {topicInsights.length === 0 && !insightsLoading && (
                  <button
                    onClick={() => loadTopicInsights(selectedTrend.topic)}
                    className="w-full flex items-center justify-center gap-2 px-4 py-3 bg-mailchimp-yellow
                             text-mailchimp-dark rounded-lg font-medium hover:bg-mailchimp-cavendish
                             transition-colors"
                  >
                    <Lightbulb className="w-5 h-5" />
                    Generate Marketing Insights for This Trend
                  </button>
                )}

                {insightsLoading && (
                  <div className="flex items-center justify-center gap-2 py-4 text-gray-500">
                    <Loader2 className="w-5 h-5 animate-spin" />
                    <span>Generating insights with AI...</span>
                  </div>
                )}

                {/* Topic Insights */}
                {topicInsights.length > 0 && (
                  <div className="space-y-3">
                    <h4 className="text-sm font-semibold text-gray-500 uppercase flex items-center gap-2">
                      <Lightbulb className="w-4 h-4 text-mailchimp-yellow" />
                      AI-Generated Insights
                    </h4>
                    {topicInsights.map(insight => (
                      <div key={insight.id}
                        className="bg-gray-50 rounded-lg p-4 border border-gray-200 space-y-2">
                        <div className="flex items-start justify-between">
                          <h5 className="font-semibold text-mailchimp-dark">{insight.title}</h5>
                          <div className="flex items-center gap-1 shrink-0 ml-2">
                            <Star className="w-3 h-3 text-mailchimp-yellow fill-mailchimp-yellow" />
                            <span className="text-xs font-bold">{insight.relevanceScore.toFixed(1)}</span>
                          </div>
                        </div>
                        <p className="text-sm text-gray-600">{insight.description}</p>
                        <p className="text-sm text-gray-700"><strong>Action:</strong> {insight.actionableAdvice}</p>

                        {insight.mailchimpIntegration && (
                          <div className="mt-2 bg-mailchimp-yellow bg-opacity-10 rounded-lg p-3 border
                                        border-mailchimp-yellow border-opacity-30 space-y-1">
                            <div className="flex items-center gap-1 text-xs text-gray-500 font-medium mb-1">
                              <Mail className="w-3 h-3" /> Mailchimp Campaign
                            </div>
                            <p className="text-sm">
                              <strong>Subject:</strong> {insight.mailchimpIntegration.suggestedSubjectLine}
                            </p>
                            <p className="text-sm">
                              <strong>Theme:</strong> {insight.mailchimpIntegration.suggestedContentTheme}
                            </p>
                            <div className="flex items-center gap-2 text-sm">
                              <Users className="w-3 h-3 text-gray-400" />
                              {insight.mailchimpIntegration.targetAudience}
                            </div>
                            {insight.mailchimpIntegration.suggestedTags.length > 0 && (
                              <div className="flex items-center gap-1 flex-wrap">
                                <Tag className="w-3 h-3 text-gray-400" />
                                {insight.mailchimpIntegration.suggestedTags.map(tag => (
                                  <span key={tag} className="px-2 py-0.5 bg-white rounded-full text-xs border border-gray-200">
                                    {tag}
                                  </span>
                                ))}
                              </div>
                            )}
                          </div>
                        )}
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function getSampleTrends(): Trend[] {
  return [
    { topic: 'AI-Powered Personalization', category: 'ai_marketing', popularityScore: 92, summary: 'Brands are leveraging AI to deliver hyper-personalized email content at scale.', earliestTimestamp: '2025-01-10T00:00:00Z', latestTimestamp: '2025-01-15T00:00:00Z', sourceUrls: ['https://example.com/ai-personalization'], relatedTopics: ['Machine Learning', 'Dynamic Content'], createdAt: '2025-01-10T00:00:00Z', updatedAt: '2025-01-15T00:00:00Z' },
    { topic: 'Short-Form Video Marketing', category: 'video_marketing', popularityScore: 87, summary: 'TikTok and Reels continue to dominate engagement metrics across demographics.', earliestTimestamp: '2025-01-08T00:00:00Z', latestTimestamp: '2025-01-15T00:00:00Z', sourceUrls: ['https://example.com/video-marketing'], relatedTopics: ['TikTok', 'Instagram Reels'], createdAt: '2025-01-08T00:00:00Z', updatedAt: '2025-01-15T00:00:00Z' },
    { topic: 'Zero-Party Data Collection', category: 'analytics', popularityScore: 78, summary: 'Marketers are shifting to zero-party data strategies as cookies phase out.', earliestTimestamp: '2025-01-05T00:00:00Z', latestTimestamp: '2025-01-14T00:00:00Z', sourceUrls: ['https://example.com/zero-party-data'], relatedTopics: ['Privacy', 'First-Party Data'], createdAt: '2025-01-05T00:00:00Z', updatedAt: '2025-01-14T00:00:00Z' },
    { topic: 'Interactive Email Content', category: 'email_marketing', popularityScore: 75, summary: 'AMP for Email and interactive elements are driving higher engagement rates.', earliestTimestamp: '2025-01-06T00:00:00Z', latestTimestamp: '2025-01-13T00:00:00Z', sourceUrls: ['https://example.com/interactive-email'], relatedTopics: ['AMP Email', 'Gamification'], createdAt: '2025-01-06T00:00:00Z', updatedAt: '2025-01-13T00:00:00Z' },
    { topic: 'Micro-Influencer Partnerships', category: 'influencer_marketing', popularityScore: 71, summary: 'Brands prefer micro-influencers for authentic audience engagement.', earliestTimestamp: '2025-01-07T00:00:00Z', latestTimestamp: '2025-01-12T00:00:00Z', sourceUrls: ['https://example.com/micro-influencers'], relatedTopics: ['Creator Economy', 'UGC'], createdAt: '2025-01-07T00:00:00Z', updatedAt: '2025-01-12T00:00:00Z' },
    { topic: 'Voice Search Optimization', category: 'seo', popularityScore: 65, summary: 'Voice search is reshaping SEO strategies for local and mobile queries.', earliestTimestamp: '2025-01-03T00:00:00Z', latestTimestamp: '2025-01-11T00:00:00Z', sourceUrls: ['https://example.com/voice-seo'], relatedTopics: ['Smart Speakers', 'Local SEO'], createdAt: '2025-01-03T00:00:00Z', updatedAt: '2025-01-11T00:00:00Z' },
  ];
}

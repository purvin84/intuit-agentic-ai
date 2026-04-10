import { TrendingUp, Clock } from 'lucide-react';
import type { Trend } from '../types';
import { CATEGORY_LABELS, CATEGORY_COLORS } from '../types';

interface TrendCardProps {
  trend: Trend;
  onClick: () => void;
}

export default function TrendCard({ trend, onClick }: TrendCardProps) {
  const categoryColor = CATEGORY_COLORS[trend.category] || '#888';
  const categoryLabel = CATEGORY_LABELS[trend.category] || trend.category;

  const freshness = trend.latestTimestamp
    ? getRelativeTime(new Date(trend.latestTimestamp))
    : 'Unknown';

  return (
    <div
      onClick={onClick}
      className="bg-white rounded-xl shadow-sm border border-gray-100 p-5 cursor-pointer
                 hover:shadow-md hover:border-mailchimp-yellow transition-all duration-200"
    >
      <div className="flex items-start justify-between mb-3">
        <span
          className="inline-block px-2.5 py-0.5 rounded-full text-xs font-medium"
          style={{
            backgroundColor: categoryColor + '20',
            color: categoryColor,
          }}
        >
          {categoryLabel}
        </span>
        <div className="flex items-center gap-1 text-sm text-gray-500">
          <TrendingUp className="w-4 h-4" />
          <span className="font-semibold">{trend.popularityScore.toFixed(1)}</span>
        </div>
      </div>

      <h3 className="text-base font-bold text-mailchimp-dark mb-2 line-clamp-2">
        {trend.topic}
      </h3>

      <p className="text-sm text-gray-600 line-clamp-2 mb-3">
        {trend.summary || 'Click to view details'}
      </p>

      <div className="flex items-center justify-between text-xs text-gray-400">
        <div className="flex items-center gap-1">
          <Clock className="w-3 h-3" />
          <span>{freshness}</span>
        </div>
        {trend.sourceUrls && (
          <span>{trend.sourceUrls.length} source{trend.sourceUrls.length !== 1 ? 's' : ''}</span>
        )}
      </div>

      {/* Popularity bar */}
      <div className="mt-3 w-full bg-gray-100 rounded-full h-1.5">
        <div
          className="h-1.5 rounded-full transition-all duration-500"
          style={{
            width: `${Math.min(100, trend.popularityScore)}%`,
            backgroundColor: categoryColor,
          }}
        />
      </div>
    </div>
  );
}

function getRelativeTime(date: Date): string {
  const now = new Date();
  const diffMs = now.getTime() - date.getTime();
  const diffHours = Math.floor(diffMs / (1000 * 60 * 60));

  if (diffHours < 1) return 'Just now';
  if (diffHours < 24) return `${diffHours}h ago`;
  const diffDays = Math.floor(diffHours / 24);
  if (diffDays === 1) return '1 day ago';
  if (diffDays < 7) return `${diffDays} days ago`;
  return date.toLocaleDateString();
}

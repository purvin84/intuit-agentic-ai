import { useState, useEffect } from 'react';
import { Plus, Trash2, ToggleLeft, ToggleRight, RefreshCw, Globe } from 'lucide-react';
import type { Source } from '../types';
import { getAllSources, createSource, deleteSource, toggleSource } from '../services/api';

export default function SourceConfig() {
  const [sources, setSources] = useState<Source[]>([]);
  const [loading, setLoading] = useState(true);
  const [showAddForm, setShowAddForm] = useState(false);
  const [newSource, setNewSource] = useState<Partial<Source>>({
    endpoint: '',
    name: '',
    category: 'general',
    crawlFrequencyMinutes: 60,
    enabled: true,
  });

  useEffect(() => {
    loadSources();
  }, []);

  const loadSources = async () => {
    setLoading(true);
    try {
      const data = await getAllSources();
      setSources(data);
    } catch {
      setSources(getSampleSources());
    } finally {
      setLoading(false);
    }
  };

  const handleAdd = async () => {
    if (!newSource.endpoint) return;
    try {
      const created = await createSource(newSource);
      setSources([...sources, created]);
      setShowAddForm(false);
      setNewSource({ endpoint: '', name: '', category: 'general', crawlFrequencyMinutes: 60, enabled: true });
    } catch {
      // Demo mode - add locally
      setSources([...sources, {
        ...newSource,
        endpoint: newSource.endpoint!,
        crawlFrequencyMinutes: newSource.crawlFrequencyMinutes || 60,
        enabled: newSource.enabled ?? true,
      } as Source]);
      setShowAddForm(false);
    }
  };

  const handleToggle = async (endpoint: string, currentEnabled: boolean) => {
    try {
      await toggleSource(endpoint, !currentEnabled);
    } catch { /* demo mode */ }
    setSources(sources.map(s =>
      s.endpoint === endpoint ? { ...s, enabled: !s.enabled } : s
    ));
  };

  const handleDelete = async (endpoint: string) => {
    try {
      await deleteSource(endpoint);
    } catch { /* demo mode */ }
    setSources(sources.filter(s => s.endpoint !== endpoint));
  };

  return (
    <div className="space-y-6">
      <div className="flex items-center justify-between">
        <div>
          <h2 className="text-2xl font-bold text-mailchimp-dark">Data Sources</h2>
          <p className="text-gray-500 mt-1">
            Configure crawl sources without redeployment
          </p>
        </div>
        <button
          onClick={() => setShowAddForm(true)}
          className="flex items-center gap-2 px-4 py-2 bg-mailchimp-yellow text-mailchimp-dark rounded-lg font-medium hover:bg-mailchimp-cavendish transition-colors"
        >
          <Plus className="w-4 h-4" />
          Add Source
        </button>
      </div>

      {/* Add Source Form */}
      {showAddForm && (
        <div className="bg-white rounded-xl shadow-sm border border-gray-200 p-6">
          <h3 className="font-semibold mb-4">Add New Source</h3>
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">Endpoint URL</label>
              <input
                type="url"
                value={newSource.endpoint}
                onChange={e => setNewSource({ ...newSource, endpoint: e.target.value })}
                placeholder="https://example.com/marketing-blog"
                className="w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:ring-2 focus:ring-mailchimp-yellow focus:border-transparent"
              />
            </div>
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">Name</label>
              <input
                type="text"
                value={newSource.name}
                onChange={e => setNewSource({ ...newSource, name: e.target.value })}
                placeholder="Marketing Blog"
                className="w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:ring-2 focus:ring-mailchimp-yellow focus:border-transparent"
              />
            </div>
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">Category</label>
              <select
                value={newSource.category}
                onChange={e => setNewSource({ ...newSource, category: e.target.value })}
                className="w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:ring-2 focus:ring-mailchimp-yellow focus:border-transparent"
              >
                <option value="general">General</option>
                <option value="blog">Marketing Blog</option>
                <option value="news">Industry News</option>
                <option value="social">Social Media</option>
                <option value="forum">Forum</option>
              </select>
            </div>
            <div>
              <label className="block text-sm font-medium text-gray-700 mb-1">Crawl Frequency (min)</label>
              <input
                type="number"
                value={newSource.crawlFrequencyMinutes}
                onChange={e => setNewSource({ ...newSource, crawlFrequencyMinutes: parseInt(e.target.value) || 60 })}
                min={15}
                className="w-full border border-gray-300 rounded-lg px-3 py-2 text-sm focus:ring-2 focus:ring-mailchimp-yellow focus:border-transparent"
              />
            </div>
          </div>
          <div className="flex justify-end gap-2 mt-4">
            <button
              onClick={() => setShowAddForm(false)}
              className="px-4 py-2 text-sm text-gray-600 hover:text-gray-800"
            >
              Cancel
            </button>
            <button
              onClick={handleAdd}
              className="px-4 py-2 bg-mailchimp-dark text-white rounded-lg text-sm font-medium hover:bg-mailchimp-peppercorn transition-colors"
            >
              Add Source
            </button>
          </div>
        </div>
      )}

      {/* Sources Table */}
      {loading ? (
        <div className="flex justify-center py-12">
          <div className="animate-spin rounded-full h-8 w-8 border-b-2 border-mailchimp-yellow"></div>
        </div>
      ) : (
        <div className="bg-white rounded-xl shadow-sm border border-gray-100 overflow-hidden">
          <table className="w-full">
            <thead className="bg-gray-50 border-b border-gray-200">
              <tr>
                <th className="text-left px-5 py-3 text-xs font-semibold text-gray-500 uppercase">Source</th>
                <th className="text-left px-5 py-3 text-xs font-semibold text-gray-500 uppercase">Category</th>
                <th className="text-left px-5 py-3 text-xs font-semibold text-gray-500 uppercase">Frequency</th>
                <th className="text-left px-5 py-3 text-xs font-semibold text-gray-500 uppercase">Last Crawled</th>
                <th className="text-center px-5 py-3 text-xs font-semibold text-gray-500 uppercase">Status</th>
                <th className="text-center px-5 py-3 text-xs font-semibold text-gray-500 uppercase">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-gray-100">
              {sources.map(source => (
                <tr key={source.endpoint} className="hover:bg-gray-50">
                  <td className="px-5 py-4">
                    <div className="flex items-center gap-3">
                      <Globe className="w-4 h-4 text-gray-400 shrink-0" />
                      <div>
                        <p className="text-sm font-medium text-mailchimp-dark">
                          {source.name || source.endpoint}
                        </p>
                        <p className="text-xs text-gray-400 truncate max-w-xs">{source.endpoint}</p>
                      </div>
                    </div>
                  </td>
                  <td className="px-5 py-4">
                    <span className="px-2 py-1 bg-gray-100 rounded text-xs">{source.category || 'general'}</span>
                  </td>
                  <td className="px-5 py-4 text-sm text-gray-600">
                    <div className="flex items-center gap-1">
                      <RefreshCw className="w-3 h-3" />
                      {source.crawlFrequencyMinutes}m
                    </div>
                  </td>
                  <td className="px-5 py-4 text-sm text-gray-500">
                    {source.lastCrawled
                      ? new Date(source.lastCrawled).toLocaleString()
                      : 'Never'}
                  </td>
                  <td className="px-5 py-4 text-center">
                    <button onClick={() => handleToggle(source.endpoint, source.enabled)}>
                      {source.enabled ? (
                        <ToggleRight className="w-6 h-6 text-green-500 inline" />
                      ) : (
                        <ToggleLeft className="w-6 h-6 text-gray-400 inline" />
                      )}
                    </button>
                  </td>
                  <td className="px-5 py-4 text-center">
                    <button
                      onClick={() => handleDelete(source.endpoint)}
                      className="text-gray-400 hover:text-red-500 transition-colors"
                    >
                      <Trash2 className="w-4 h-4 inline" />
                    </button>
                  </td>
                </tr>
              ))}
              {sources.length === 0 && (
                <tr>
                  <td colSpan={6} className="px-5 py-12 text-center text-gray-400">
                    No sources configured. Click "Add Source" to get started.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}

function getSampleSources(): Source[] {
  return [
    { endpoint: 'https://blog.hubspot.com/marketing', name: 'HubSpot Marketing Blog', category: 'blog', crawlFrequencyMinutes: 60, enabled: true, lastCrawled: new Date(Date.now() - 3600000).toISOString() },
    { endpoint: 'https://contentmarketinginstitute.com', name: 'Content Marketing Institute', category: 'blog', crawlFrequencyMinutes: 120, enabled: true, lastCrawled: new Date(Date.now() - 7200000).toISOString() },
    { endpoint: 'https://www.socialmediaexaminer.com', name: 'Social Media Examiner', category: 'social', crawlFrequencyMinutes: 60, enabled: true },
    { endpoint: 'https://moz.com/blog', name: 'Moz SEO Blog', category: 'blog', crawlFrequencyMinutes: 180, enabled: false },
    { endpoint: 'https://www.reddit.com/r/marketing', name: 'Reddit r/marketing', category: 'forum', crawlFrequencyMinutes: 30, enabled: true, lastCrawled: new Date(Date.now() - 1800000).toISOString() },
    { endpoint: 'https://neilpatel.com/blog', name: 'Neil Patel Blog', category: 'blog', crawlFrequencyMinutes: 120, enabled: true },
  ];
}

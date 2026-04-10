import { Routes, Route, NavLink } from 'react-router-dom';
import { BarChart3, Lightbulb, Settings, TrendingUp } from 'lucide-react';
import TrendDashboard from './components/TrendDashboard';
import InsightPanel from './components/InsightPanel';
import SourceConfig from './components/SourceConfig';

function App() {
  return (
    <div className="min-h-screen bg-mailchimp-coconut">
      {/* Header */}
      <header className="bg-mailchimp-dark text-white shadow-lg">
        <div className="max-w-7xl mx-auto px-4 py-4 flex items-center justify-between">
          <div className="flex items-center gap-3">
            <TrendingUp className="w-8 h-8 text-mailchimp-yellow" />
            <div>
              <h1 className="text-xl font-bold">Trend Intelligence</h1>
              <p className="text-sm text-gray-400">Powered by Mailchimp</p>
            </div>
          </div>
          <nav className="flex gap-1">
            <NavLink
              to="/"
              end
              className={({ isActive }) =>
                `flex items-center gap-2 px-4 py-2 rounded-lg text-sm font-medium transition-colors ${
                  isActive
                    ? 'bg-mailchimp-yellow text-mailchimp-dark'
                    : 'text-gray-300 hover:bg-gray-800'
                }`
              }
            >
              <BarChart3 className="w-4 h-4" />
              Trends
            </NavLink>
            <NavLink
              to="/insights"
              className={({ isActive }) =>
                `flex items-center gap-2 px-4 py-2 rounded-lg text-sm font-medium transition-colors ${
                  isActive
                    ? 'bg-mailchimp-yellow text-mailchimp-dark'
                    : 'text-gray-300 hover:bg-gray-800'
                }`
              }
            >
              <Lightbulb className="w-4 h-4" />
              Insights
            </NavLink>
            <NavLink
              to="/sources"
              className={({ isActive }) =>
                `flex items-center gap-2 px-4 py-2 rounded-lg text-sm font-medium transition-colors ${
                  isActive
                    ? 'bg-mailchimp-yellow text-mailchimp-dark'
                    : 'text-gray-300 hover:bg-gray-800'
                }`
              }
            >
              <Settings className="w-4 h-4" />
              Sources
            </NavLink>
          </nav>
        </div>
      </header>

      {/* Main Content */}
      <main className="max-w-7xl mx-auto px-4 py-6">
        <Routes>
          <Route path="/" element={<TrendDashboard />} />
          <Route path="/insights" element={<InsightPanel />} />
          <Route path="/sources" element={<SourceConfig />} />
        </Routes>
      </main>
    </div>
  );
}

export default App;

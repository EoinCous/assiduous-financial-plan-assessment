import {
  ArrowRight,
  BarChart3,
  FileText,
  Layers3,
  Plus,
  Sparkles,
  Upload,
} from "lucide-react";
import { Link } from "react-router-dom";
import EmptyState from "../components/EmptyState";

const overviewCards = [
  { label: "Documents", value: "—", icon: FileText, detail: "No documents added" },
  { label: "Assumptions", value: "—", icon: Layers3, detail: "Not configured" },
  { label: "Model status", value: "—", icon: BarChart3, detail: "No model yet" },
];

export default function DashboardPage() {
  return (
    <div className="dashboard-page">
      <section className="welcome-section">
        <div className="welcome-copy">
          <div className="eyebrow">
            <span className="eyebrow-line" />
            YOUR PLANNING WORKSPACE
          </div>
          <h1>Good planning starts<br className="desktop-break" /> with a clear picture.</h1>
          <p>
            Bring your financial information together and build a plan you can
            move forward with.
          </p>
          <Link className="primary-button" to="/documents">
            <Plus size={17} />
            Start with your documents
            <ArrowRight size={16} />
          </Link>
        </div>
        <div className="welcome-art" aria-hidden="true">
          <div className="art-glow" />
          <div className="art-orbit orbit-one" />
          <div className="art-orbit orbit-two" />
          <div className="art-sun" />
          <div className="art-landscape landscape-back" />
          <div className="art-landscape landscape-front" />
          <div className="art-marker marker-one" />
          <div className="art-marker marker-two" />
          <div className="art-marker marker-three" />
          <div className="art-caption">A thoughtful view<br />of what comes next</div>
        </div>
        <div className="welcome-footer">
          <span className="welcome-footer-icon">
            <Sparkles size={14} />
          </span>
          <span>Your workspace is ready when you are.</span>
        </div>
      </section>

      <section className="overview-section" aria-labelledby="overview-heading">
        <div className="section-heading">
          <div>
            <h2 id="overview-heading">Plan overview</h2>
            <p>A starting point for your financial plan.</p>
          </div>
          <span className="period-label">OVERVIEW</span>
        </div>
        <div className="overview-grid">
          {overviewCards.map((card) => {
            const Icon = card.icon;
            return (
              <article className="overview-card" key={card.label}>
                <div className="overview-card-top">
                  <span>{card.label}</span>
                  <Icon size={17} strokeWidth={1.8} />
                </div>
                <div className="overview-value">{card.value}</div>
                <div className="overview-detail">
                  <span className="detail-dot" />
                  {card.detail}
                </div>
              </article>
            );
          })}
        </div>
      </section>

      <div className="dashboard-lower-grid">
        <section className="panel forecast-panel" aria-labelledby="forecast-heading">
          <div className="panel-heading">
            <div>
              <h2 id="forecast-heading">Financial outlook</h2>
              <p>Your plan will take shape here.</p>
            </div>
            <span className="chart-period">5 YEAR VIEW</span>
          </div>
          <div className="chart-placeholder">
            <div className="chart-grid-lines" aria-hidden="true">
              <span />
              <span />
              <span />
              <span />
            </div>
            <EmptyState
              icon={BarChart3}
              title="Your financial outlook starts here"
              description="Add your source documents to begin building a view of your business."
            />
            <div className="chart-years" aria-hidden="true">
              <span>Year 1</span>
              <span>Year 2</span>
              <span>Year 3</span>
              <span>Year 4</span>
              <span>Year 5</span>
            </div>
          </div>
        </section>

        <section className="panel next-steps-panel" aria-labelledby="steps-heading">
          <div className="panel-heading">
            <div>
              <h2 id="steps-heading">A few first steps</h2>
              <p>Set up the foundations for your plan.</p>
            </div>
          </div>
          <div className="steps-list">
            <Link to="/documents" className="step-link">
              <span className="step-icon"><Upload size={17} /></span>
              <span className="step-copy">
                <span>Add your documents</span>
                <span>Bring your source material together</span>
              </span>
              <ArrowRight size={16} />
            </Link>
            <Link to="/assumptions" className="step-link">
              <span className="step-icon"><Layers3 size={17} /></span>
              <span className="step-copy">
                <span>Review your assumptions</span>
                <span>Define the thinking behind your plan</span>
              </span>
              <ArrowRight size={16} />
            </Link>
            <Link to="/financial-model" className="step-link">
              <span className="step-icon"><BarChart3 size={17} /></span>
              <span className="step-copy">
                <span>Explore your financial model</span>
                <span>See how your plan is taking shape</span>
              </span>
              <ArrowRight size={16} />
            </Link>
          </div>
          <div className="steps-note">
            <FileText size={15} />
            <span>No financial information has been added yet.</span>
          </div>
        </section>
      </div>

      <footer className="page-footer">
        <span>ASSIDUOUS FINANCIAL PLAN ASSESSMENT</span>
        <span>Thoughtful planning, one step at a time.</span>
      </footer>
    </div>
  );
}

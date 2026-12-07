import { ArrowRight } from "lucide-react";
import { Link } from "react-router-dom";
import EmptyState from "../components/EmptyState";
import type { NavigationItem } from "../routes";

interface PlaceholderPageProps {
  page: NavigationItem;
}

export default function PlaceholderPage({ page }: PlaceholderPageProps) {
  const Icon = page.icon;

  return (
    <div className="placeholder-page">
      <div className="page-title-block">
        <div className="eyebrow">
          <span className="eyebrow-line" />
          FINANCIAL PLANNING
        </div>
        <h1>{page.label}</h1>
        <p>{page.description}</p>
      </div>
      <section className="panel placeholder-panel">
        <EmptyState
          icon={Icon}
          title={`${page.label} will appear here`}
          description="This workspace is ready for your financial plan. No information has been added yet."
        />
        <Link to="/" className="text-link">
          Return to dashboard
          <ArrowRight size={15} />
        </Link>
      </section>
    </div>
  );
}

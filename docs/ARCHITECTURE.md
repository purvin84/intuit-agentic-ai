# Trend Intelligence Platform — System Architecture

## High-Level Architecture

```mermaid
graph TB
    subgraph "Users & Clients"
        Dashboard["Dashboard<br/>React + TypeScript<br/>:3000"]
        Mailchimp["Mailchimp<br/>Integration"]
    end

    subgraph "AWS Compute"
        subgraph "ECS Fargate"
            Controller["Trend Controller<br/>Spring Boot<br/>:8080"]
            InsightsAPI["Insights API<br/>Spring Boot + Caffeine<br/>:8081"]
        end
        Lambda["Trend Agent<br/>Lambda + Bedrock Converse<br/>Agentic Loop"]
    end

    subgraph "AWS Messaging"
        EventBridge["EventBridge<br/>Schedule: every 15 min"]
        SQS["SQS Queue<br/>trend-crawl-jobs<br/>(+ DLQ)"]
    end

    subgraph "AWS Storage"
        SourcesDB[("DynamoDB<br/>TrendSources")]
        TrendsDB[("DynamoDB<br/>TrendTopics")]
        DedupDB[("DynamoDB<br/>CrawlContentDedup<br/>TTL: 7 days")]
        S3Data[("S3<br/>Raw Markdown<br/>yyyy/MM/dd/HH/mm")]
        S3Vectors[("S3<br/>Vector Embeddings<br/>JSON + text chunks")]
        Secrets["AWS Secrets Manager<br/>Auth Tokens"]
    end

    subgraph "AWS AI"
        NovaPro["Bedrock Nova Pro<br/>LLM + Tool Use"]
        Titan["Bedrock Titan Text<br/>Embeddings 1024-dim"]
    end

    subgraph "Web Sources"
        Blogs["Marketing Blogs<br/>HubSpot, Moz, etc"]
        APIs["Authenticated APIs<br/>X, Meta, etc"]
        JSPages["JS-Rendered Pages<br/>Cloudflare-protected"]
    end

    %% Dashboard flows
    Dashboard -->|REST| InsightsAPI
    Mailchimp -.->|REST| InsightsAPI

    %% Controller flow
    EventBridge -->|trigger| Controller
    Controller -->|read eligible sources| SourcesDB
    Controller -->|LLM URL suggestions| NovaPro
    Controller -->|store URL list| S3Data
    Controller -->|enqueue CrawlJob| SQS

    %% Lambda Agent flow
    SQS -->|message trigger| Lambda
    Lambda -->|Converse API + tools| NovaPro

    %% Agent tool calls
    Lambda -.->|crawl_website| Blogs
    Lambda -.->|crawl_website| APIs
    Lambda -.->|crawl_website| JSPages
    Lambda -->|resolve auth token| Secrets
    Lambda -->|MinHash dedup check| DedupDB
    Lambda -->|store markdown| S3Data
    Lambda -->|generate_embeddings| Titan
    Lambda -->|store vectors + chunks| S3Vectors
    Lambda -->|identify_trends LLM| NovaPro
    Lambda -->|persist trends| TrendsDB
    Lambda -->|update last crawled| SourcesDB

    %% Insights API flow
    InsightsAPI -->|read trends| TrendsDB
    InsightsAPI -->|read sources| SourcesDB
    InsightsAPI -->|generate insights LLM| NovaPro
    InsightsAPI -->|store token on create| Secrets

    classDef aws fill:#FF9900,stroke:#232F3E,color:#000
    classDef storage fill:#3F48CC,stroke:#232F3E,color:#fff
    classDef ai fill:#845EF7,stroke:#232F3E,color:#fff
    classDef external fill:#51CF66,stroke:#232F3E,color:#000
    classDef client fill:#FFE01B,stroke:#241C15,color:#241C15

    class Controller,InsightsAPI,Lambda,EventBridge,SQS aws
    class SourcesDB,TrendsDB,DedupDB,S3Data,S3Vectors,Secrets storage
    class NovaPro,Titan ai
    class Blogs,APIs,JSPages external
    class Dashboard,Mailchimp client
```

---

## Crawl Pipeline Data Flow

```mermaid
sequenceDiagram
    autonumber
    participant EB as EventBridge
    participant Ctrl as Controller (ECS)
    participant DDB as DynamoDB
    participant LLM as Nova Pro
    participant S3 as S3
    participant Q as SQS
    participant Agent as Lambda Agent
    participant Tools as Agent Tools
    participant Web as Web Sources

    EB->>Ctrl: trigger every 15 min
    Ctrl->>DDB: findEligibleForCrawl()
    Ctrl->>LLM: suggest additional URLs
    LLM-->>Ctrl: JSON array of URLs
    Ctrl->>S3: store URL list
    Ctrl->>Q: enqueue CrawlJob

    Q->>Agent: SQS trigger
    Agent->>Agent: create TrendIntelligenceAgent<br/>with tools + Converse API

    loop Agentic Loop (parallel tool execution)
        Agent->>LLM: Converse(messages, tools)
        LLM-->>Agent: tool_use blocks (multiple)

        par crawl_website for each URL
            Agent->>Tools: crawl_website(url)
            Tools->>DDB: resolveAuth(url) via Secrets Manager
            Tools->>Web: HTTP GET with auth headers
            alt Bot challenge detected
                Tools->>Web: Selenium with stealth
            end
            Tools->>Tools: MinHash signature
            Tools->>DDB: check CrawlDedup
            alt Duplicate
                Tools-->>Agent: {duplicate: true}
            else New content
                Tools->>S3: store markdown
                Tools-->>Agent: {s3_path, excerpt}
            end
        and generate_embeddings
            Agent->>Tools: generate_embeddings(s3_path)
            Tools->>S3: read markdown
            Tools->>LLM: Titan embed (per chunk)
            Tools->>S3: store vectors + chunks JSON
            Tools-->>Agent: {embeddings_s3_prefix}
        end

        Agent->>LLM: tool results
    end

    Agent->>Tools: identify_trends(prefixes)
    Tools->>S3: read all vector embeddings
    Tools->>LLM: analyze chunks for trends
    LLM-->>Tools: trend JSON
    Tools->>DDB: upsert TrendTopics
    Tools-->>Agent: {created, updated}

    Agent->>LLM: final summary
    LLM-->>Agent: end_turn
```

---

## AI Agent Tool Orchestration

```mermaid
graph LR
    subgraph "Bedrock Converse API Agentic Loop"
        Prompt[User Prompt:<br/>process URLs]
        LLM{Nova Pro<br/>LLM}
        Decide{Stop reason?}
        Exec[Execute Tools<br/>in Parallel]
        Results[Tool Results]
    end

    subgraph "Registered Tools"
        T1[crawl_website<br/>→ HTTP/Selenium crawler<br/>→ MinHash dedup<br/>→ S3 storage]
        T2[generate_embeddings<br/>→ Titan Text<br/>→ S3 vector JSON]
        T3[identify_trends<br/>→ LLM analysis<br/>→ DDB upsert]
        T4[update_source_crawled<br/>→ DDB timestamp]
    end

    Prompt --> LLM
    LLM --> Decide
    Decide -->|tool_use| Exec
    Exec --> T1
    Exec --> T2
    Exec --> T3
    Exec --> T4
    T1 --> Results
    T2 --> Results
    T3 --> Results
    T4 --> Results
    Results --> LLM
    Decide -->|end_turn| Done[Final Summary]

    classDef tool fill:#FFE01B,stroke:#241C15,color:#241C15
    classDef llm fill:#845EF7,stroke:#241C15,color:#fff
    class T1,T2,T3,T4 tool
    class LLM llm
```

---

## Authentication Flow (Secrets Manager)

```mermaid
sequenceDiagram
    autonumber
    participant User
    participant UI as Dashboard
    participant API as Insights API
    participant SM as Secrets Manager
    participant DDB as DynamoDB<br/>TrendSources
    participant Agent as Lambda Agent
    participant Web as Auth API<br/>(X, Meta, etc)

    Note over User,DDB: Setup Phase
    User->>UI: Configure X API source<br/>+ raw Bearer token
    UI->>API: POST /sources {authType, authToken}
    API->>SM: storeToken(endpoint, rawToken)
    SM-->>API: secretId
    API->>DDB: save Source {authSecretId, authType}
    API-->>UI: Source response<br/>(secretId masked)

    Note over Agent,Web: Crawl Phase
    Agent->>DDB: findByEndpoint(url)
    DDB-->>Agent: Source {authSecretId, authType}
    Agent->>SM: getToken(authSecretId)
    SM-->>Agent: rawToken (in memory only)
    Agent->>Agent: build AuthConfig
    Agent->>Web: GET url<br/>Authorization: Bearer token
    Web-->>Agent: API response
    Note over Agent: Token never logged,<br/>never in conversation history
```

---

## Storage Paths

| Bucket / Table | Path / Key Pattern | Purpose |
|---|---|---|
| `s3://trend-intelligence-data` | `raw-markdown/{yyyy/MM/dd/HH/mm}/{uuid}.md` | Raw crawled markdown (rounded to 5-min intervals) |
| `s3://trend-intelligence-data` | `url-lists/{yyyy/MM/dd/HH/mm}/{uuid}.json` | Controller's URL discovery output |
| `s3://trend-intelligence-vectors` | `vectors/{yyyy/MM/dd/HH/mm}/{uuid}/chunk-NNN.json` | Per-chunk vector embeddings + original text |
| DDB `TrendSources` | PK: `endpoint` | Configurable crawl sources + auth refs |
| DDB `TrendTopics` | PK: `topic`, GSI: `category-index` | Identified trends with popularity scores |
| DDB `CrawlContentDedup` | PK: `contentHash`, TTL: `ttl` (7 days) | MinHash dedup records |
| Secrets Manager | `trend-source/{host}-{hash}` | Auth tokens (never in DDB) |

---

## Module Dependencies

```mermaid
graph TD
    Common[trend-common<br/>models, repos, AWS clients]
    Crawler[trend-crawler<br/>HTTP + Selenium + sanitizer]
    Controller[trend-controller<br/>ECS orchestration]
    Agent[trend-agent<br/>Lambda + tools]
    Insights[trend-insights-api<br/>REST API]
    Infra[infrastructure<br/>AWS CDK]
    Dashboard[trend-dashboard<br/>React + TS]

    Controller --> Common
    Agent --> Common
    Agent --> Crawler
    Crawler --> Common
    Insights --> Common
    Infra --> Common
    Dashboard -.->|HTTP| Insights

    classDef module fill:#FFFDF6,stroke:#241C15
    classDef frontend fill:#FFE01B,stroke:#241C15
    class Common,Crawler,Controller,Agent,Insights,Infra module
    class Dashboard frontend
```

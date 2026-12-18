use anyhow::{anyhow, Context, Result};
use axum::http::HeaderMap;
use reqwest::Method;
use serde_json::Value;
use std::time::Duration;
use uuid::Uuid;

#[derive(Clone)]
pub struct AgentSession {
    port: u16,
    token: String,
}

impl std::fmt::Debug for AgentSession {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("AgentSession")
            .field("port", &self.port)
            .finish_non_exhaustive()
    }
}

impl AgentSession {
    pub fn new(port: u16) -> Self {
        let token = format!("{}{}", Uuid::new_v4().simple(), Uuid::new_v4().simple());
        Self { port, token }
    }

    pub fn token(&self) -> &str {
        &self.token
    }

    fn url(&self, path: &str) -> String {
        format!("http://127.0.0.1:{}{path}", self.port)
    }
}

#[derive(Debug, Clone)]
pub struct RemoteAgentClient {
    http: reqwest::Client,
}

impl RemoteAgentClient {
    pub fn new() -> Result<Self> {
        let http = reqwest::Client::builder()
            .no_proxy()
            .redirect(reqwest::redirect::Policy::none())
            .timeout(Duration::from_secs(30))
            .build()
            .context("failed to build reqwest client")?;
        Ok(Self { http })
    }

    pub async fn get_json(&self, session: &AgentSession, path: &str) -> Result<Value> {
        let response = self
            .request(session, Method::GET, path, &HeaderMap::new(), None)
            .await?;
        let status = response.status();
        let text = response
            .text()
            .await
            .context("failed to read response body")?;
        if !status.is_success() {
            return Err(anyhow!("HTTP {}: {}", status, text.trim()));
        }
        serde_json::from_str(&text).context("failed to parse JSON")
    }

    pub async fn post_json(
        &self,
        session: &AgentSession,
        path: &str,
        body: &Value,
    ) -> Result<reqwest::Response> {
        self.http
            .post(session.url(path))
            .bearer_auth(session.token())
            .json(body)
            .send()
            .await
            .context("failed to send JSON request")
    }

    pub async fn request(
        &self,
        session: &AgentSession,
        method: Method,
        path: &str,
        headers: &HeaderMap,
        body: Option<Vec<u8>>,
    ) -> Result<reqwest::Response> {
        let mut request = self.http.request(method, session.url(path));
        for (name, value) in headers {
            if name.as_str() != "authorization" {
                request = request.header(name, value);
            }
        }
        request = request.bearer_auth(session.token());
        if let Some(body) = body {
            request = request.body(body);
        }
        request.send().await.context("failed to proxy request")
    }
}

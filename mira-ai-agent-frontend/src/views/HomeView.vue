<template>
  <div class="home">
    <header>
      <p class="eyebrow">Trip Planner</p>
      <h1>行程规划大师</h1>
      <p class="lead">从多人会合、旅行规划或行程咨询开始。</p>
    </header>

    <section class="cards">
      <router-link class="card meetup" to="/meetup">
        <span>功能一</span>
        <h2>找个中间点</h2>
        <p>根据参与者出发位置和交通方式，寻找合适的会合地点。</p>
      </router-link>

      <router-link class="card trip" to="/trip">
        <span>功能二</span>
        <h2>规划旅行</h2>
        <p>按目的地、天数、预算和偏好生成每日行程。</p>
      </router-link>

      <router-link class="card chat" to="/chat">
        <span>自由对话</span>
        <h2>问问行程顾问</h2>
        <p>结合城市知识库回答出行问题，支持多轮对话。</p>
      </router-link>
    </section>
  </div>
</template>

<style scoped>
.home {
  min-height: 100vh;
  max-width: 980px;
  margin: 0 auto;
  padding: 72px 24px;
}

.eyebrow {
  letter-spacing: 0.18em;
  text-transform: uppercase;
  color: var(--muted);
  font-size: 12px;
}

h1 {
  margin: 8px 0 12px;
  font-size: 40px;
}

.lead {
  color: var(--muted);
  margin-bottom: 40px;
}

.cards {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 20px;
}

.card {
  display: block;
  min-height: 240px;
  padding: 28px;
  border-radius: 28px;
  border: 1px solid var(--line);
  background: var(--panel);
  transition: transform 0.2s ease, border-color 0.2s ease;
}

.card:hover {
  transform: translateY(-4px);
}

.card span {
  color: var(--muted);
  font-size: 13px;
}

.card h2 {
  margin: 16px 0 12px;
  font-size: 28px;
}

.card.meetup:hover {
  border-color: #4d9078;
}

.card.trip:hover {
  border-color: #d28b47;
}

.card.chat:hover {
  border-color: #6686bb;
}

@media (max-width: 720px) {
  .cards {
    grid-template-columns: 1fr;
  }
  h1 {
    font-size: 32px;
  }
}
</style>

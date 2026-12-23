<script setup>
import {routeLabel} from './activityRoute'
import {
  publicActivity,
  inWindow,
  range,
  phase,
  mayEnter,
  enterTest,
  mayExit,
  exitActivity,
  signupStates,
} from './activityPlan'
import { whiteContrast } from './siteWidgets'
import SiteBanner from './SiteBanner.vue'
import MoreChoices from './MoreChoices.vue'
import Dashboard from './Dashboard.vue'
import Like from './Like.vue'
import Picture from './Picture.vue'
import RelativeTime from './RelativeTime.vue'
import Pager from './Pager.vue'
import EntryLogo from './EntryLogo.vue'
import ListSort from './ListSort.vue'
import StatusTabs from './StatusTabs.vue'
import { computed, ref } from 'vue'
import IssueList from './IssueList.vue'
import { openIssue, reset, query } from './feedback'
import ContentThumb from './ContentThumb.vue'
import ActivityCompare from './ActivityCompare.vue'
import {
  ArrowRight,
  ChevronRight,
  MessageCircle,
  MessagesSquare,
  Plus,
  Search,
  FlaskConical,
  Users,
  PencilLine,
  Columns2,
} from 'lucide-vue-next'
import {
  data as d,
  activityLabel,
  canSubmitActivityFeedback,
  online,
  personal,
  can,
  section,
  category,
  circle,
  filter,
  searchPlaceholder,
  facets,
  posts,
  go,
  openDiscussion,
  show,
  replies,
  save,
  stamp,
  busy,
} from './store'

const emit = defineEmits(['find-activity'])
const comparing = ref(null)
const activities = computed(() => d.value.activities.filter(publicActivity))
const signups = computed(() => d.value.signups.filter(publicActivity))
const comparable = (items) => items.filter((a) => ['发布', '进行中'].includes(phase(a)))
function prepare(id) {
  comparing.value = null
  emit('find-activity', id)
}
const home = computed(() => section.value === 'home')
function selectSignupState(value) {
  filter.value = ''
  facets.value = value === '全部' ? {} : { status: value }
}
const groups = computed(() => d.value.circles)
function activityIssues(id) {
  reset()
  query.value.activity = id
  go('my-issues')
}
function membership(g) {
  if (
    section.value === 'my-circles' &&
    g.joined &&
    !confirm('退出后将无法继续查看圈内讨论，确定退出「' + g.name + '」？')
  )
    return
  save('membership/' + g.id + '/' + !g.joined, {}, 'POST', g.joined ? '已退出圈子' : '已加入圈子')
}
const blocks = computed(() =>
  home.value
    ? (d.value.homeBlocks || []).map((block) =>
        block.key === 'activities' ? { ...block, items: block.items.filter(publicActivity) } : block,
      )
    : section.value === 'categories'
      ? [{ key: 'categories', items: d.value.categories }]
      : ['posts', 'my-posts'].includes(section.value)
        ? [{ key: 'posts', items: posts.value }]
        : [],
)
function widgetStyle(color) {
  if (!color) return
  // Keep the chosen tint and darken only low-contrast links and button backgrounds.
  return {
    '--tone': color,
    '--accent': whiteContrast(color) < 4.5 ? 'color-mix(in srgb, var(--tone) 38%, #10232a)' : color,
  }
}
function visit(href) {
  const target = href.split('#')[1]
  if (target === 'compose') quick()
  else if (target?.startsWith('activities/')) show('activityInfo', { id: target.split('/')[1] })
  else if (target?.startsWith('posts/')) openDiscussion(target.split('/')[1])
  else if (target) go(target)
}
const quick = () => (!online.value || can('post:add') ? show('post') : go('posts'))
</script>

<template>
  <ActivityCompare v-if="comparing" :initial-items="comparing" @close="comparing = null" @prepare="prepare" />
  <div v-if="!home && !personal" class="panel directory-tools" :class="section">
    <label class="search">
      <Search />
      <input v-model="filter" type="search" :placeholder="searchPlaceholder" :aria-label="section === 'circles' ? '搜索圈子名称' : '搜索当前页面'" />
    </label>
    <div class="selectors">
      <template v-if="section === 'posts'">
        <select v-model="category" aria-label="板块">
          <option value="">全部板块</option>
          <option v-for="c in d.categories" :key="c.id" :value="c.id">{{ c.name }}</option>
        </select>
        <select v-model="circle" aria-label="可见讨论">
          <option value="">所有可见讨论</option>
          <option v-for="g in d.circles.filter((c) => c.joined || can('posts:view'))" :key="g.id" :value="g.id">
            {{ g.name }}
          </option>
        </select>
      </template>
      <select v-if="section === 'activities'" v-model="facets.status" aria-label="活动状态">
        <option :value="undefined">全部状态</option>
        <option v-for="s in ['发布', '待测试', '进行中']" :key="s" :value="s">
          {{ activityLabel(s) }}
        </option>
      </select>
      <button
        v-if="section === 'activities' && comparable(activities).length >= 2"
        class="outline"
        @click="comparing = comparable(activities)"
      >
        <Columns2 />对比要求
      </button>
      <ListSort v-if="section !== 'activities'" />
    </div>
    <button v-if="section === 'posts' && (!online || can('post:add'))" class="primary" @click="show('post')">
      <Plus />发布讨论
    </button>
    <template v-if="section === 'posts'">
      <MoreChoices kind="categories" @select="category = $event" />
      <MoreChoices kind="circles" :joined="!can('posts:view')" @select="circle = $event" />
    </template>
  </div>
  <div v-if="blocks.length" :class="{ 'home-blocks': home, 'initial-home': home && d.site?.initial }">
    <div
      v-for="block in blocks"
      :key="block.id || block.key"
      :data-module="block.key"
      :data-widget="block.id"
      :class="[
        block.size,
        {
          'widget-grid': block.display?.layout === 'grid',
          'widget-list': block.display?.layout === 'list',
          'no-summary': block.display?.hideSummary,
          'no-meta': block.display?.hideMeta,
        },
        { full: block.full, wide: !block.full && block.wide && d.view.columns > 1, tinted: block.color },
      ]"
      :style="widgetStyle(block.color)"
    >
      <template v-if="block.key === 'banner'">
        <template v-if="block.items.length">
          <h2 v-if="block.title" class="banner-title">{{ block.title }}</h2>
          <p class="widget-note" v-if="block.display?.subtitle">{{ block.display.subtitle }}</p>
          <SiteBanner :options="block.display" :banners="block.items" @visit="visit" />
        </template>
        <div v-else class="hero">
          <div class="eyebrow"><span></span>社区平台 · 产品共创计划</div>
          <h1>{{ d.overrides?.hero_text || block.title || d.view.hero_text || '好想法，从一次交流开始' }}</h1>
          <p>{{ block.display?.subtitle || d.site?.subtitle }}</p>
          <div class="actions">
            <button class="primary" @click="visit(block.display?.destination || d.site.destination)">
              <PencilLine />{{
                (block.display?.destination || d.site.destination) === '#compose' && online && !can('post:add')
                  ? '浏览讨论'
                  : block.display?.button || d.site.button
              }}
            </button>
            <button v-if="!block.display?.hideSecondary" class="white" @click="go('activities')">
              参与测试 <ArrowRight />
            </button>
          </div>
        </div>
      </template>
      <Dashboard v-else-if="block.key === 'cards'" :key="d.username" />
      <template v-else-if="block.key === 'categories'">
        <div v-if="home" class="section-title">
          <h2>
            <span
              >{{ block.title || '探索板块'
              }}<small v-if="block.display?.subtitle" class="widget-note">{{ block.display.subtitle }}</small></span
            >
          </h2>
          <button
            v-if="
              !block.display?.hideMore &&
              (block.display?.more || block.items.length >= block.count || Object.keys(block.filters || {}).length)
            "
            @click="go('categories')"
          >
            {{ block.display?.more || '全部板块' }}
          </button>
          <button v-if="!block.display?.hideMore" @click="go('posts')">全部讨论 <ChevronRight /></button>
        </div>
        <div v-if="home && !block.items.length" class="panel empty">
          {{ block.display?.empty || '暂无相关板块' }}
        </div>
        <div class="grid cats">
          <button
            class="panel cat"
            v-for="c in block.items.filter((x) => x.status)"
            :key="c.id"
            @click="go('posts', c.id)"
          >
            <EntryLogo kind="categories" :item="c" />
            <div>
              <h3>{{ c.name }}</h3>
              <p>{{ c.description }}</p>
            </div>
            <ChevronRight />
          </button>
        </div>
      </template>
      <section v-else-if="block.key === 'posts'" class="panel">
        <div v-if="home" class="bar">
          <h2>
            <MessagesSquare /><span
              >{{ block.title || '最新讨论'
              }}<small v-if="block.display?.subtitle" class="widget-note">{{ block.display.subtitle }}</small></span
            >
          </h2>
          <button v-if="!block.display?.hideMore" @click="go('posts')">
            {{ block.display?.more || '查看更多' }} <ChevronRight />
          </button>
        </div>
        <div v-if="section === 'my-posts'" class="directory-tools post-tools">
          <label class="search"><Search /><input type="search" v-model="filter" :placeholder="searchPlaceholder" aria-label="搜索我的帖子" /></label>
          <select aria-label="帖子范围" v-model="facets.scope">
            <option :value="undefined">所有范围</option>
            <option value="public">公开</option>
            <option value="joined">圈内</option>
          </select>
          <button class="primary" v-if="can('post:add')" @click="show('post')"><Plus />发布讨论</button>
        </div>
        <a
          v-for="p in block.items"
          :key="p.id"
          class="topic"
          :href="'#posts/' + p.id"
          @click="openDiscussion(p.id, $event)"
        >
          <div class="post-preview">
            <Picture :version="p.avatar">
              <span class="initial">{{ (p.author || '社区成员').slice(0, 1) }}</span>
            </Picture>
            <div class="post-byline">
              <b>{{ p.author || '社区成员' }}</b>
              <small><RelativeTime :value="p.create_time" /></small>
              <small v-if="p.circle">{{ p.circle }}</small>
            </div>
            <div class="post-reactions">
              <Like :item="p" kind="posts" />
              <span class="count"><MessageCircle />{{ p.comments ?? replies(p.id).length }}</span>
            </div>
            <div class="post-text">
              <div class="actions">
                <span :class="'tag tone' + (p.category_id % 4)">{{ p.category }}</span>
                <h3>{{ p.title }}</h3>
              </div>
              <p>{{ p.content }}</p>
            </div>
            <ContentThumb :html="p.content_html" />
          </div>
        </a>
        <div v-if="!block.items.length" class="empty">{{ block.display?.empty || '还没有相关讨论' }}</div>
      </section>
      <section v-else-if="block.key === 'circles'" class="panel">
        <div class="bar">
          <h2>
            <Users /><span
              >{{ block.title || '兴趣圈子'
              }}<small v-if="block.display?.subtitle" class="widget-note">{{ block.display.subtitle }}</small></span
            >
          </h2>
          <button v-if="!block.display?.hideMore" @click="go('circles')">
            {{ block.display?.more || '全部圈子' }} <ChevronRight />
          </button>
        </div>
        <article v-for="g in block.items" :key="g.id" class="topic circle-row">
          <EntryLogo kind="circles" :item="g" />
          <div>
            <h3>{{ g.name }}</h3>
            <small>{{ g.members }} 位成员 · {{ g.product_tag || g.scene || '兴趣圈子' }}</small>
            <p>{{ g.description }}</p>
          </div>
          <button v-if="g.joined || can('posts:view')" @click="go('posts', '', g.id)">圈内讨论</button>
          <button v-else-if="!online || can('circle:join')" class="outline" :disabled="busy" @click="membership(g)">
            加入圈子
          </button>
        </article>
        <div v-if="!block.items.length" class="empty">{{ block.display?.empty || '暂无相关圈子' }}</div>
      </section>
      <aside v-else-if="block.key === 'activities'" class="panel">
        <div class="bar">
          <h2>
            <FlaskConical /><span
              >{{ block.title || '测试招募'
              }}<small v-if="block.display?.subtitle" class="widget-note">{{ block.display.subtitle }}</small></span
            >
          </h2>
          <div class="actions">
            <button v-if="comparable(block.items).length >= 2" @click="comparing = comparable(block.items)">
              <Columns2 />对比要求
            </button>
            <button v-if="!block.display?.hideMore" @click="go('activities')">
              {{ block.display?.more || '全部' }} <ChevronRight />
            </button>
          </div>
        </div>
        <button v-for="a in block.items" :key="a.id" class="recruit" @click="show('activityInfo', a)">
          <div class="recruit-title">
            <EntryLogo kind="activities" :item="a" />
            <h3>{{ a.title }}</h3>
            <span class="tag">{{ activityLabel(phase(a)) }}</span>
          </div>
          <small v-if="a.recruit_start">招募 · {{ range(a, 'recruit') }}</small>
          <small v-if="routeLabel(a)">{{routeLabel(a)}}</small><p class="summary">{{ a.test_content }}</p>
          <b>查看活动</b>
        </button>
        <p class="empty" v-if="!block.items.length">{{ block.display?.empty || '暂无相关活动' }}</p>
      </aside>
    </div>
  </div>
  <div v-if="section === 'circles' || section === 'my-circles'" class="grid directory-grid">
    <article v-for="g in groups" :key="g.id" class="panel card">
      <div class="circle-meta">
        <EntryLogo kind="circles" :item="g" />
        <small><Users />{{ g.members }} 位成员</small>
      </div>
      <h2>{{ g.name }}</h2>
      <small v-if="g.product_tag || g.scene">{{ [g.product_tag, g.scene].filter(Boolean).join(' · ') }}</small>
      <p>{{ g.description }}</p>
      <div v-if="!online || g.joined || can('posts:view') || can('circle:join')" class="actions">
        <button v-if="g.joined || can('posts:view')" class="primary" @click="go('posts', '', g.id)">圈内讨论</button>
        <button
          v-if="!online || can('circle:join')"
          :class="g.joined ? 'danger exit-action' : 'primary'"
          :disabled="busy"
          @click="membership(g)"
        >
          {{ g.joined ? '退出' : '加入圈子' }}
        </button>
      </div>
    </article>
    <div v-if="!groups.length" class="empty">暂无相关圈子</div>
  </div>
  <template v-else-if="section === 'activities'">
    <div class="grid directory-grid">
      <article v-for="a in activities" :key="a.id" class="panel card">
        <div class="row">
          <EntryLogo kind="activities" :item="a" />
          <div class="activity-state">
            <small v-if="a.participation">{{ a.participation }}</small>
            <span class="tag dot">{{ activityLabel(phase(a)) }}</span>
          </div>
        </div>
        <h2>{{ a.title }}</h2>
        <small v-if="a.recruit_start">招募 · {{ range(a, 'recruit') }}</small>
        <small v-if="routeLabel(a)">{{routeLabel(a)}}</small><p class="summary">{{ a.test_content }}</p>
        <div class="actions">
          <button class="primary" @click="show('activityInfo', a)">查看活动</button>
          <button
            v-if="canSubmitActivityFeedback(a.participation) && inWindow(a, 'feedback')"
            class="outline"
            @click="openIssue('new', a.id)"
          >
            提交反馈
          </button>
          <button v-if="mayEnter(a)" class="outline" @click="enterTest(a.id)">进入测试网站</button>
          <button v-if="mayExit(a)" class="danger exit-action" :disabled="busy" @click="exitActivity(a)">退出</button>
        </div>
      </article>
      <div v-if="!activities.length" class="empty">暂无相关活动</div>
    </div>
  </template>
  <section v-else-if="section === 'signups'" class="panel signups">
    <StatusTabs :selected="facets.status" :tabs="['全部', ...signupStates]" @select="selectSignupState" />
    <div v-for="s in signups" :key="s.id" class="topic">
      <EntryLogo kind="activities" :item="d.activities.find((a) => a.id === s.activity_id) || s" />
      <div>
        <h3>{{ s.title }}</h3>
        <p>{{ s.remark || '暂无备注' }}</p>
        <template v-if="s.recruit_start">
          <small>{{ activityLabel(phase(s)) }} · 测试 {{ range(s, 'test') }}</small>
          <small>问题与建议 · {{ range(s, 'feedback') }}</small>
        </template>
        <small>报名编号 #{{ s.id }} · 报名时间 {{ stamp(s.signup_time) }}</small>
      </div>
      <span class="tag">{{ s.participate_status }}</span>
      <div class="actions">
        <button @click="show('activityInfo', { id: s.activity_id })">查看活动</button>
        <button
          v-if="canSubmitActivityFeedback(s.participate_status) && inWindow(s, 'feedback')"
          @click="openIssue('new', s.activity_id)"
        >
          {{ s.recruit_start ? '发布问题或建议' : '提交反馈' }}
        </button>
        <button v-if="mayEnter(s)" @click="enterTest(s.activity_id)">进入测试网站</button>
        <button @click="activityIssues(s.activity_id)">历史反馈</button>
        <button v-if="mayExit(s)" class="danger exit-action" :disabled="busy" @click="exitActivity(s)">退出</button>
      </div>
    </div>
    <div v-if="!signups.length" class="empty">暂无相关报名</div>
  </section>
  <IssueList v-else-if="section === 'my-issues'">
    <button v-if="can('issue:add')" class="primary" @click="openIssue('new')"><Plus />提交反馈</button>
  </IssueList>
  <Pager v-if="!home && section !== 'my-issues'" />
</template>
<style scoped>
.widget-note {
  font-size: 13px;
  font-weight: 400;
  line-height: 1.5;
  margin: 4px 0;
}
.widget-list .cats {
  grid-template-columns: 1fr;
}
.widget-grid > :is(section, aside),
.widget-grid .cats {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 300px), 1fr));
}
.widget-grid .bar,
.widget-grid .empty {
  grid-column: 1/-1;
}
.widget-grid :is(.topic, .recruit) {
  min-width: 0;
  align-self: stretch;
  border-top: 1px solid var(--line);
}
.no-summary :is(.topic p, .cat p, .summary, .thumb),
.no-meta
  :is(
    .cat > svg,
    .entry-logo,
    .post-byline,
    .post-reactions,
    .portrait,
    .initial,
    .circle-row small,
    .recruit .tag,
    .recruit small
  ) {
  display: none;
}
.no-meta .post-preview .post-text {
  grid-column: 1/-1;
}

.home-blocks {
  display: grid;
  grid-template-columns: repeat(var(--cols), minmax(0, 1fr));
  gap: 22px;
  align-items: start;
}
.home-blocks > div {
  min-width: 0;
  overflow-wrap: anywhere;
  container-type: inline-size;
}
@media (min-width: 791px) {
  .home-blocks > .wide {
    grid-column: span 2;
  }
}
.banner-title {
  margin-bottom: 12px;
}
.circle-row {
  --logo-size: 38px;
}
.circle-row > div {
  flex: 1;
}
.home-blocks .section-title {
  flex-wrap: wrap;
  gap: 8px;
}
.home-blocks .tinted {
  --soft: color-mix(in srgb, var(--tone) 9%, white);
}
.tinted :is(.bar, .cat, .hero) {
  background-color: var(--soft);
  border-radius: 14px 14px 0 0;
}
.tinted .cat {
  border-radius: 14px;
}
.tinted .hero {
  background-image: linear-gradient(110deg, var(--soft), color-mix(in srgb, var(--tone) 22%, white));
  border-radius: 20px;
}
.tinted :is(.panel, .site-banner) {
  border: 1px solid color-mix(in srgb, var(--tone) 26%, white);
}
.tinted :is(h2, .eyebrow, .hero h1) {
  color: color-mix(in srgb, var(--accent) 58%, #101e29);
}
.tinted .eyebrow span {
  background: var(--accent);
}
.home-blocks .small :is(.topic, .recruit, .cat, .bar) {
  padding: 11px 15px;
  min-height: 0;
}
.home-blocks .small :is(.summary, .topic p, .cat p, .recruit b, .hero p, .eyebrow) {
  display: none;
}
.home-blocks .small .hero {
  padding: 18px 4%;
}
.small .hero h1 {
  font-size: 24px;
}
.small .hero .actions {
  margin-top: 12px;
}
.home-blocks .large :is(.topic, .recruit, .cat) {
  padding-block: 29px;
}
.large .hero {
  padding-block: 58px;
}
.large :is(.topic h3, .recruit-title h3, .cat h3) {
  font-size: 19px;
}
.large .topic p {
  white-space: normal;
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 3;
}
.small :deep(.site-banner img) {
  height: clamp(120px, 16cqw, 240px);
}
.large :deep(.site-banner img) {
  height: clamp(230px, 36cqw, 510px);
}
.large :deep(.site-banner.contain img) {
  height: auto;
  max-height: clamp(230px, 37.5cqw, 510px);
}
.home-blocks > .full {
  grid-column: 1/-1;
}
@media (min-width: 791px) {
  .initial-home {
    grid-template-columns: minmax(0, 1.95fr) minmax(0, 1fr);
  }
}
.home-blocks :is(.hero, .cats) {
  margin: 0;
}
.home-blocks .section-title {
  margin-top: 0;
}
.home-blocks .section-title h2 {
  margin-right: auto;
}
@container (max-width: 370px) {
  .circle-row {
    flex-wrap: wrap;
    gap: 10px;
  }
  .circle-row > div {
    flex-basis: 55%;
  }
  .home-blocks .cat {
    padding: 12px;
    gap: 9px;
  }
}
@container (max-width:650px) {
  .home-blocks .hero .actions {
    flex-wrap: wrap;
    gap: 8px;
  }
  .home-blocks .hero :is(h1, p) {
    max-width: 100%;
  }
  .home-blocks .hero button {
    padding: 10px 13px;
    max-width: 100%;
    white-space: normal;
  }
  .home-blocks .cats {
    grid-template-columns: 1fr;
  }
  .home-blocks .hero {
    padding: 22px;
    background-size: cover;
  }
  .home-blocks .hero h1 {
    font-size: 25px;
  }
  .home-blocks .bar {
    padding: 14px;
  }
  .home-blocks .topic {
    padding: 13px;
  }
}
@media (max-width: 790px) {
  .home-blocks {
    grid-template-columns: minmax(0, 1fr);
    gap: 16px;
  }
}

.directory-tools,
.selectors {
  display: flex;
  align-items: center;
  gap: 12px;
}
.directory-tools {
  padding: 14px 18px;
  margin-bottom: 18px;
  flex-wrap: wrap;
}
.directory-tools.post-tools {
  margin-bottom: 0;
  border-bottom: 1px solid var(--line);
}
.directory-tools .search {
  flex: 1 1 160px;
  max-width: 440px;
  margin-right: auto;
  background: #f6f9f9;
  border-color: transparent;
  gap: 10px;
}
.directory-tools .search:focus-within {
  background: white;
  border-color: var(--accent);
  box-shadow: 0 0 0 3px var(--soft);
}
.directory-tools :is(.search, select, button) {
  height: 42px;
}
.directory-tools select {
  width: 156px;
  text-overflow: ellipsis;
  color: #254447;
}
.posts select:first-child {
  width: 140px;
}
.posts select:nth-child(2) {
  width: 176px;
}
.directory-tools :deep(details) {
  flex: 1 0 48%;
}
.directory-grid .empty {
  grid-column: 1 / -1;
  background: white;
  border-radius: 15px;
  border: 1px solid var(--line);
}
.directory-grid .card {
  padding: 22px 24px;
  gap: 8px;
}
.directory-grid .card > :first-child {
  margin-bottom: 6px;
}
.directory-grid .card h2 {
  line-height: 1.45;
  font-size: 18px;
}
.directory-grid .card p {
  color: #536b6e;
  font-size: 14px;
  line-height: 1.75;
  margin-bottom: 10px;
}
.directory-grid .card .actions {
  border-top: 1px solid var(--line);
  padding-top: 16px;
  margin-top: auto;
}

.directory-grid .card .actions button:not(.exit-action) {
  padding: 9px 15px;
}
.exit-action {
  margin-inline-start: auto;
  min-width: 44px;
  min-height: 40px;
  justify-content: flex-end;
  align-self: flex-end;
}
.activity-state {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 6px 12px;
}
.circle-meta {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.circle-meta small {
  display: inline-flex;
  padding: 5px 10px;
  border-radius: 20px;
  background: #f4f7f7;
  font-variant-numeric: tabular-nums;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}
.circle-meta svg {
  width: 16px;
  height: 16px;
}
.recruit-title h3 {
  flex: 1;
  font-size: 16px;
}
.recruit-title {
  width: 100%;
  --logo-size: 36px;
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 16px;
  color: #172e33;
  font-weight: 650;
  overflow-wrap: anywhere;
}
.signups .topic > div:first-of-type {
  flex: 1;
  min-width: 0;
}
.signups .topic .actions {
  flex-wrap: wrap;
  gap: 16px;
  align-self: flex-end;
}
.signups .topic .actions button {
  min-height: 40px;
}
@media (min-width: 791px) {
  .signups .topic {
    display: grid;
    grid-template-columns: auto minmax(0, 1fr) auto;
    row-gap: 10px;
  }
  .signups .topic > :is(.entry-logo, div:first-of-type) {
    grid-row: span 2;
  }
  .signups .topic > .tag {
    place-self: start end;
  }
}
@media (max-width: 960px) {
  .directory-tools,
  .selectors {
    gap: 8px;
  }
  .directory-tools {
    padding: 12px;
    margin-bottom: 14px;
  }
  .directory-tools select {
    width: 134px;
    padding: 8px;
  }
  .posts select:first-child {
    width: 112px;
  }
  .posts select:nth-child(2) {
    width: 138px;
  }
  .directory-tools :is(button, .search) {
    padding-inline: 12px;
  }
  .directory-tools .search {
    flex-basis: 140px;
  }
  .directory-grid .card {
    padding: 18px;
  }
}
@media (max-width: 790px) {
  .cat {
    --logo-size: 34px;
  }
  .directory-grid {
    gap: 12px;
  }
  .directory-tools .search {
    max-width: none;
  }
  .posts .selectors {
    order: 1;
    width: 100%;
    display: grid;
    grid-template-columns: 1fr 1.3fr 1.1fr;
    gap: 6px;
  }
  .directory-tools :deep(details) {
    order: 2;
  }
  .posts .selectors select {
    width: 100%;
    font-size: 13px;
    padding-inline: 5px;
  }
  .directory-tools :is(.search, select, button) {
    height: 40px;
  }
  .signups .topic {
    display: grid;
    grid-template-columns: auto minmax(0, 1fr) auto;
    gap: 10px;
    align-items: start;
    --logo-size: 36px;
  }
  .signups .topic .actions {
    grid-column: 1 / -1;
    gap: 6px clamp(8px, calc(12vw - 30px), 16px);
    font-size: 14px;
  }
  .signups .topic small {
    font-size: 12px;
  }
  .signups .topic p {
    white-space: normal;
    overflow-wrap: anywhere;
  }
}
@media (max-width: 540px) {
  .directory-tools.post-tools .search {
    flex-basis: 100%;
  }
  .post-tools select {
    flex: 1;
  }
  .directory-tools .search {
    flex-basis: 110px;
    gap: 6px;
    padding-inline: 8px;
  }
  .directory-tools {
    padding: 10px;
  }
  .directory-tools:not(.posts) select {
    width: 120px;
  }
  .directory-grid .card {
    --logo-size: 40px;
  }
}
@media (max-width: 360px) {
  .posts .selectors select {
    padding-inline: 1px;
    font-size: 12px;
  }
  .cat {
    --logo-size: 28px;
    padding: 10px;
    gap: 7px;
  }
}

.post-preview {
  display: grid;
  grid-template-columns: 32px minmax(0, 1fr) auto;
  gap: 5px 10px;
  align-items: start;
}
.post-preview :is(.initial, .portrait) {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  grid-row: 1 / 3;
}
.initial {
  display: grid;
  place-items: center;
  background: var(--soft);
  color: var(--accent);
}
.post-byline,
.post-reactions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 2px 10px;
  min-height: 28px;
  color: var(--muted);
  font-size: 13px;
}
.post-reactions {
  justify-content: flex-end;
}
.post-text {
  min-width: 0;
}
.post-text:not(:has(+ .thumb)) {
  grid-column: 2 / -1;
}
.post-text p {
  margin-bottom: 0;
}
.post-preview .thumb {
  justify-self: end;
}
@media (max-width: 600px) {
  .post-preview {
    grid-template-columns: 28px minmax(0, 1fr) auto;
    column-gap: 8px;
  }
  .post-preview :is(.initial, .portrait) {
    width: 28px;
    height: 28px;
  }
  .post-reactions {
    max-width: 105px;
    gap: 4px;
  }
  .post-byline small {
    font-size: 12px;
  }
}
.topic > div:first-of-type {
  flex: 1;
}
.summary {
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 3;
  overflow: hidden;
}
</style>

<script setup>
import { computed } from 'vue'
import { visibleTo, whiteContrast } from './siteWidgets'
import { go } from './store'

const props = defineProps({ site: Object, signed: Boolean })
const blocks = computed(() =>
  props.site.modules.filter(
    (m) =>
      m.key === 'foot' &&
      visibleTo(m, props.signed) &&
      (m.title || m.display.subtitle || m.links?.length || m.display.copyright || m.display.icp || m.display.police),
  ),
)
function style(m) {
  const color = m.color || props.site.primary_color
  return {
    '--ink': whiteContrast(color) < 4.5 ? 'color-mix(in srgb, ' + color + ' 38%, #10232a)' : color,
    '--justify': { left: 'flex-start', right: 'flex-end' }[m.display.align] || 'center',
    textAlign: m.display.align || 'center',
    gridColumn: m.full ? '1 / -1' : m.wide && props.site.columns > 1 ? 'span 2' : 'auto',
  }
}
// Live preview can receive incomplete form values before server validation.
function href(value) {
  if (/^(https:\/\/|\/?#)/.test(value)) return value
}
function visit(event, link) {
  if (link.newTab || !/^\/?#/.test(link.href) || event.ctrlKey || event.metaKey || event.shiftKey || event.altKey)
    return
  event.preventDefault()
  go(link.href.split('#')[1])
}
</script>

<template>
  <footer v-if="blocks.length" class="wrap site-footer" :style="{ '--columns': site.columns }">
    <div v-for="m in blocks" :key="m.id" :data-widget="m.id" :class="m.size" :style="style(m)">
      <strong v-if="m.title">{{ m.title }}</strong>
      <p v-if="m.display.subtitle">{{ m.display.subtitle }}</p>
      <div
        v-if="m.links?.length"
        role="navigation"
        :aria-label="m.display.linkLabel || '页脚链接'"
        class="links"
        :data-separator="m.display.separator || 'bar'"
        :class="{ vertical: m.display.linkLayout === 'vertical' }"
      >
        <span v-if="m.display.linkLabel !== ''" class="caption"
          >{{ m.display.linkLabel ?? '友情链接' }}{{ /[：:]$/.test(m.display.linkLabel) ? '' : '：' }}</span
        >
        <a
          v-for="(link, index) in m.links"
          :key="index"
          :href="href(link.href)"
          :target="link.newTab ? '_blank' : '_self'"
          rel="noopener noreferrer"
          @click="visit($event, link)"
          >{{ link.label }}</a
        >
      </div>
      <p v-if="m.display.copyright || m.display.icp || m.display.police" class="legal">
        <span v-if="m.display.copyright">{{ m.display.copyright }}</span>
        <template v-for="key in ['icp', 'police']" :key="key">
          <a v-if="m.display[key]" :href="href(m.display[key + 'Url'])" target="_blank" rel="noopener noreferrer">{{
            m.display[key]
          }}</a>
        </template>
      </p>
    </div>
  </footer>
</template>

<style scoped>
.site-footer {
  display: grid;
  grid-template-columns: repeat(var(--columns), minmax(0, 1fr));
  gap: 0 18px;
  margin-top: 26px;
  border-top: 1px solid var(--line);
  color: #48566a;
  overflow-wrap: anywhere;
}
.site-footer > div {
  min-width: 0;
  padding: 1.3em 0;
  font-size: 14px;
  container-type: inline-size;
}
.site-footer .small {
  font-size: 12px;
  padding: 0.8em 0;
}
.site-footer .large {
  font-size: 16px;
  padding: 1.65em 0;
}
strong {
  display: block;
  color: var(--ink);
  font-size: 1.1em;
}
p {
  color: inherit;
  font-size: inherit;
}
.site-footer > div > * + * {
  margin-top: 0.45em;
}
.links,
.legal {
  display: flex;
  flex-wrap: wrap;
  justify-content: var(--justify);
  gap: 0.35em 1.1em;
  align-items: baseline;
}
.legal span {
  white-space: pre-line;
}
.links {
  column-gap: 0;
}
.caption {
  margin-right: 0.45em;
}
a {
  display: block;
  max-width: 100%;
  color: var(--ink);
  font: inherit;
}
a:hover,
a:focus-visible {
  text-decoration: underline;
  text-underline-offset: 0.2em;
}
.links a + a {
  position: relative;
  margin-left: 2em;
  max-width: calc(100% - 2em);
}
.links a + a::before {
  position: absolute;
  left: -1em;
  top: 0.3em;
  height: 1em;
  border-left: 1px solid currentColor;
  content: '';
  pointer-events: none;
}
.links[data-separator='dot'] a + a::before {
  height: 0.23em;
  width: 0.23em;
  top: 0.71em;
  background: currentColor;
  border: 0;
  border-radius: 50%;
}
.links[data-separator='space'] a + a::before,
.links.vertical a + a::before {
  display: none;
}
.links.vertical {
  display: block;
}
.links.vertical a {
  margin: 0.4em 0 0;
  max-width: 100%;
}
@container (max-width: 560px) {
  .links {
    column-gap: 1.2em;
    row-gap: 0.6em;
  }
  .caption {
    width: 100%;
    margin-right: 0;
  }
  .links a + a {
    margin-left: 0;
    max-width: 100%;
  }
  .links a + a::before {
    display: none;
  }
  .legal {
    display: block;
  }
  .legal a {
    margin-top: 0.35em;
  }
}
@media (max-width: 700px) {
  .site-footer {
    display: block;
  }
}
</style>

"use strict";

// Разрывы до тактов из Kotlin. Для повтора рисуем каждую исходную страницу один раз.
const score = document.getElementById("score");
const pages = new Map();
let visible = [];
let revision = 0;
let state;

// Одна подложка для всего созвучия на стане, включая добавочные линейки.
// Геометрию читаем только при вёрстке, во время игры меняется видимость.
function highlight(entry, staff, bounds) {
    const boxes = entry.map(head => head.element.getBBox());
    const left = Math.min(...boxes.map(b => b.x)) - 7;
    const right = Math.max(...boxes.map(b => b.x + b.width)) + 7;
    const top = Math.max(bounds.y - 3, Math.min(staff.y, ...boxes.map(b => b.y)) - 6);
    const bottom = Math.min(bounds.y + bounds.height + 3,
        Math.max(staff.y + staff.height, ...boxes.map(b => b.y + b.height)) + 6);
    const rect = document.createElementNS("http://www.w3.org/2000/svg", "rect");
    const attrs = {x: left, y: top, width: right - left, height: bottom - top, rx: 5,
        fill: "#c452af", "fill-opacity": .26, stroke: "none", visibility: "hidden"};
    for (const [key, value] of Object.entries(attrs)) rect.setAttribute(key, value);
    return {entry, rect};
}

async function engrave(xml, starts, expected, units = 2, id = 0) {
    revision = id;
    visible = [];
    pages.clear();
    state = null;
    score.replaceChildren();
    try {
        const doc = new DOMParser().parseFromString(xml, "application/xml");
        const measures = doc.querySelectorAll("measure");
        for (const index of starts) {
            if (!index) continue;
            const split = doc.createElement("print");
            split.setAttribute("new-page", "yes");
            measures[index].prepend(split);
        }
        const container = document.createElement("div");
        document.getElementById("engraving").replaceChildren(container);
        const osmd = new opensheetmusicdisplay.OpenSheetMusicDisplay(container, {
            backend: "svg", autoResize: false, newPageFromXML: true, disableCursor: true,
            autoGenerateMultipleRestMeasuresFromRestMeasures: false,
            drawTitle: false, drawPartNames: false, drawPartAbbreviations: false,
            drawMeasureNumbers: false, drawComposer: false, fingeringPosition: "aboveorbelow"
        });
        await osmd.load(doc);
        if (revision !== id) return;
        const ends = starts.slice(1).concat(measures.length);
        const count = Math.max(...starts.map((start, i) => ends[i] - start));
        // Если OSMD перенёс часть плотного такта на вторую строку, даём больше
        // места при вёрстке. На экране SVG вписывается по фактическим границам.
        let width = 165 + 155 * count;
        let list;
        for (;;) {
            container.style.width = width + "px";
            osmd.render();
            list = osmd.GraphicSheet.MeasureList;
            if (starts.every((s, i) => list[s][0].ParentMusicSystem === list[ends[i]-1][0].ParentMusicSystem)) break;
            if (width > 3200) throw Error("Слишком длинная строка");
            width = Math.ceil(width * 1.25);
        }
        // Сначала считываем геометрию со всех страниц, пока они ещё в DOM.
        let total = 0;
        for (const [i, start] of starts.entries()) {
            const svg = list[start][0].getSVGGElement().ownerSVGElement;
            const bounds = svg.getBBox();
            const bars = [];
            for (let b = start; b < ends[i]; b++) {
                const staff = list[b][0].getSVGGElement().querySelector(".vf-stave").getBBox();
                const heads = [];
                const highlights = [];
                const staves = [];
                const anchors = new Map();
                const rests = [];
                for (const measure of list[b]) {
                    const staffElement = measure.getSVGGElement();
                    staves.push(staffElement);
                    const lines = staffElement.querySelector(".vf-stave").getBBox();
                    for (const entry of measure.staffEntries) {
                        const first = heads.length;
                        const offset = Math.round(entry.relInMeasureTimestamp.RealValue * 4 * units);
                        for (const voice of entry.graphicalVoiceEntries) for (const note of voice.notes) {
                            if (!note.sourceNote.Pitch) {
                                const element = note.getNoteheadSVGs()[0];
                                if (element) {
                                    const rest = highlight([{element}], lines, bounds);
                                    rests.push({offset, staffElement, rect: rest.rect});
                                }
                                continue;
                            }
                            const key = note.sourceNote.Pitch.getHalfTone() + 12;
                            const element = note.getNoteheadSVGs()[note.vfnoteIndex];
                            if (!element) throw Error("Нет ноты в такте " + (b+1));
                            const box = element.getBBox();
                            anchors.set(offset, box.x + box.width / 2 - bounds.x + 5);
                            const group = element.closest(".vf-stavenote");
                            const before = group?.previousElementSibling;
                            const ledger = before?.classList.contains("vf-ledgers") ? before : null;
                            heads.push({id: offset * 128 + key, element, group, ledger});
                            total++;
                        }
                        if (heads.length > first) highlights.push(highlight(heads.slice(first), lines, bounds));
                    }
                }
                bars.push({left: staff.x - bounds.x + 5, width: staff.width, heads, highlights, staves, anchors, rests});
            }
            pages.set(start, {svg, bounds, bars});
        }
        if (total !== expected) throw Error("Нот " + total + " из " + expected);
        for (const {svg, bounds: b, bars} of pages.values()) {
            svg.remove();
            for (const bar of bars) for (const {rect} of [...bar.highlights, ...bar.rests]) svg.prepend(rect);
            svg.setAttribute("viewBox", [b.x-5, b.y-4, b.width+10, b.height+8].join(" "));
            svg.removeAttribute("width");
            svg.removeAttribute("height");
        }
        container.remove();
        if (state) display(state);
        Piano.ready(id);
    } catch (error) {
        if (revision === id) Piano.failed(String(error), id);
    }
}

function mount(target) {
    const row = document.createElement("section");
    const page = document.createElement("div");
    page.className = "page";
    page.appendChild(target.svg);
    row.appendChild(page);
    for (const bar of target.bars) {
        const button = document.createElement("button");
        button.onclick = () => Piano.select(bar.number);
        row.appendChild(button);
        bar.button = button;
    }
    target.page = page;
    target.captions = [];
    score.appendChild(row);
}

function fit() {
    if (!visible.length) return;
    // После поворота WebView размеры окна могут ещё учитывать предыдущую строку.
    const width = score.clientWidth || innerWidth;
    const height = (score.clientHeight || innerHeight) / visible.length;
    const h = height <= 135 ? 14 : 18;
    for (const [index, {page, bounds, bars, captions}] of visible.entries()) {
        const row = page.parentNode;
        row.style.height = height + "px";
        row.style.top = index * height + "px";
        // При смене темпа скрываем названия нот, сохраняя положение и масштаб стана.
        const footer = state.reserveCaptions || captions.length ? 20 : 0;
        const w = bounds.width + 10;
        const scale = Math.min(width / w, Math.max(1, height - h - footer) / (bounds.height + 8));
        const margin = Math.max(0, (height - h - footer - (bounds.height + 8) * scale) / 2);
        page.style.width = w * scale + "px";
        page.style.height = (bounds.height + 8) * scale + "px";
        page.style.top = (height + h - footer) / 2 + "px";
        const left = (width - w * scale) / 2;
        page.style.left = left + "px";
        for (const bar of bars) {
            bar.button.style.top = margin + "px";
            bar.button.style.height = height - 2 * margin + "px";
            bar.button.style.left = left + bar.left * scale + "px";
            bar.button.style.width = bar.width * scale + "px";
        }
        // Одна подпись для аккорда. Ограничиваем ширину расстоянием до соседних нот.
        const gap = Math.min(...captions.slice(1).map((c, i) => (c.x - captions[i].x) * scale));
        for (const {label, x} of captions) {
            const size = Math.min(14, (gap - 1) / (.63 * label.textContent.length), width / (.65 * label.textContent.length));
            label.style.fontSize = size + "px";
            const pad = size * .32 * label.textContent.length;
            label.style.left = Math.max(pad, Math.min(width - pad, left + x * scale)) + "px";
            label.style.top = height - margin - footer + "px";
        }
    }
}
window.addEventListener("resize", fit);
new ResizeObserver(fit).observe(score);

const colors = {CORRECT: "#00885d", WRONG: "#dc1738", TIMING: "#b65300"};
function display(next) {
    state = next;
    const target = pages.get(next.source);
    if (!target) return;
    let resize = target !== visible[0] || next.bars.length !== visible.reduce((n, r) => n + r.bars.length, 0);
    if (resize) {
        visible = [];
        score.replaceChildren();
        for (let i = 0; i < next.bars.length;) {
            const row = pages.get(next.source + i);
            visible.push(row);
            mount(row);
            i += row.bars.length;
        }
    }
    let i = 0;
    for (const row of visible) {
        const data = next.bars.slice(i, i + row.bars.length);
        // Ошибку в ноте показываем цветом, чтобы не сдвигать стан новой подписью.
        const labels = data.map(({captions, marks}) => {
            const result = {...captions};
            for (const [id, mark] of Object.entries(marks)) {
                if (mark !== "TIMING") continue;
                const offset = Math.floor(+id / 128);
                const text = result[offset] || "";
                if (!text.includes("!")) result[offset] = (text + " !").trim();
            }
            return result;
        });
        const key = JSON.stringify([next.reserveCaptions, labels]);
        if (resize || row.captionKey !== key) {
            row.captionKey = key;
            for (const {label} of row.captions) label.remove();
            row.captions = [];
            labels.forEach((captions, index) => {
                for (const [offset, text] of Object.entries(captions)) {
                    const x = row.bars[index].anchors.get(+offset);
                    if (x == null) continue;
                    const label = document.createElement("span");
                    label.className = "caption";
                    label.textContent = text;
                    if (text.includes("!")) label.style.color = colors.TIMING;
                    row.page.parentNode.appendChild(label);
                    row.captions.push({label, x});
                }
            });
            resize = true;
        }
        for (const bar of row.bars) {
            const {tint, extra, marks, captions, cursor, sounding = [], notes = []} = next.bars[i];
            const button = bar.button;
            bar.number = next.first + i++;
            button.disabled = !next.selectable;
            button.textContent = bar.number + (extra ? " !" : "");
            const names = Object.values(captions || {});
            if (next.selectable && !names.length) names.push(...notes);
            button.setAttribute("aria-label", "Такт " + bar.number + (names.length ? ". " + names.join(", ") : ""));
            button.className = tint + (extra ? " extra" : "");
            bar.staves.forEach((staff, j) => {
                const other = bar.staves.length === 2 && next.hand === (j ? "RIGHT" : "LEFT");
                staff.style.opacity = other || tint === "outside" ? ".33" : "";
            });
            for (const {entry, rect} of bar.highlights) {
                const active = entry.some(head => sounding.includes(head.id));
                rect.setAttribute("visibility", active ? "visible" : "hidden");
            }
            for (const {offset, staffElement, rect} of bar.rests) {
                const active = cursor === offset && !sounding.length && !staffElement.style.opacity;
                rect.setAttribute("visibility", active ? "visible" : "hidden");
            }
            for (const {id, element, group, ledger} of bar.heads) {
                const visibility = marks[id] === "hidden" ? "hidden" : "";
                if (group) group.style.visibility = visibility;
                if (ledger) ledger.style.visibility = visibility;
                const color = colors[marks[id]] || "";
                element.style.fill = color;
                element.style.stroke = color;
                element.style.strokeWidth = color ? "1.5" : "";
            }
        }
    }
    if (resize) fit();
}

#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
image="${1:-simple-org-chart:latest}"
output=target/graphviz-verification
mkdir -p "$output"
docker image inspect "$image" > "$output/image.json"
# Use the CNB launcher: it contributes the Apt launch layer to PATH and library/font paths.
docker run --rm --read-only --network none --entrypoint /cnb/lifecycle/launcher "$image" -- dot -V > "$output/runtime.txt" 2>&1
docker run --rm --read-only --network none --entrypoint /cnb/lifecycle/launcher "$image" -- /bin/bash -ec '
  font=$(find /layers/paketo-buildpacks_apt -name DejaVuSans.ttf -print -quit)
  test -n "$font"
  test -r "$font"
  printf "Font: %s\n" "$font"
  test "$(fc-match "DejaVu Sans" -f "%{file}")" = "$font"
  test -s "$GVBINDIR/config6a"
  printf "Plugin cache: %s/config6a\n" "$GVBINDIR"
' >> "$output/runtime.txt" 2>&1
cat "$output/runtime.txt"
# Python's standard library orchestrates bounded container processes and parses their output.
# Java runs the packaged application's builder and decorator, never a copied card template.
python3 - "$image" "$output" <<'PY'
import json
import math
import os
from pathlib import Path
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
import zipfile

image, output = sys.argv[1], Path(sys.argv[2]).resolve()
limit = 16 * 1024 * 1024
metadata = json.loads((output / 'image.json').read_text())[0]
build = json.loads(metadata['Config']['Labels']['io.buildpacks.build.metadata'])
assert any(b['id'] == 'paketo-buildpacks/apt' and b['version'] == '0.3.0'
           for b in build['buildpacks']), 'Expected Apt buildpack 0.3.0'
assert re.search(r'dot - graphviz version 2\.43\.0\b', (output / 'runtime.txt').read_text()), 'Unexpected Graphviz version'
assert not re.search(r'(?i)warning:|error:', (output / 'runtime.txt').read_text()), 'Packaged runtime emitted a warning/error'

# Extract only application classes and dependencies into target. The script never writes outside target.
jars = sorted(Path('target').glob('simple-org-chart-*.jar'))
assert len(jars) == 1, 'Expected exactly one packaged application JAR'
jar = jars[0]
assert jar.is_file(), 'Run ./mvnw package first'
with zipfile.ZipFile(jar) as archive:
    for name in archive.namelist():
        if name.startswith(('BOOT-INF/classes/', 'BOOT-INF/lib/')) and not name.endswith('/'):
            destination = output / 'application' / name
            assert destination.resolve().is_relative_to(output)
            destination.parent.mkdir(parents=True, exist_ok=True)
            destination.write_bytes(archive.read(name))

source = output / 'GraphvizFixtures.java'
source.write_text(r'''
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import com.jm.simpleorgchart.orgchart.OrgChartNode;
import com.jm.simpleorgchart.orgchart.image.*;
import com.jm.simpleorgchart.user.*;
import com.jm.simpleorgchart.jobrole.JobRole;
import com.jm.simpleorgchart.team.Team;

public class GraphvizFixtures {
    static Path output;
    static OrgChartNode card(int id, String name, String supplier, String role, List<OrgChartNode> children) throws Exception {
        var job = role == null ? null : JobRole.create(role);
        var user = User.create(name, EmailAddress.of("person" + id + "@example.test"), null, null, job, supplier, Set.of(UserRole.USER));
        var field = User.class.getDeclaredField("id");
        field.setAccessible(true);
        field.set(user, new UUID(0, id));
        return new OrgChartNode(new UUID(0, id), null, user, id % 3 == 0 ? Team.create("Team", "#2563eb") : null, job, children.size(), children);
    }
    static OrgChartNode card(int id, List<OrgChartNode> children) throws Exception {
        return card(id, "Employee " + id, id % 4 == 0 ? "Consulting Ltd" : null, "Engineer", children);
    }
    static OrgChartNode vacancy(int id, List<OrgChartNode> children) {
        return new OrgChartNode(new UUID(0, id), null, null, Team.create("Team", "#123456"),
            JobRole.create("Lead <R&D>"), children.size(), children);
    }
    static OrgChartNode leaf(int id) throws Exception { return card(id, List.of()); }
    static void write(String name, List<OrgChartNode> roots) throws Exception {
        Files.writeString(output.resolve(name + ".dot"), new OrgChartDotBuilder().build(roots));
    }
    public static void main(String[] args) throws Exception {
        output = Path.of(args[0]);
        if (args.length > 1) {
            var decorator = new OrgChartSvgDecorator(new OrgChartImageProperties("dot", Duration.ofSeconds(10), 16777216, 65536, 2, Duration.ofMillis(250)));
            for (String name : Arrays.copyOfRange(args, 2, args.length)) {
                var file = output.resolve(name + ".svg");
                Files.write(file, decorator.decorate(Files.readAllBytes(file)));
            }
            return;
        }
        write("minimal", List.of(leaf(1)));
        write("vacancies", List.of(vacancy(1, List.of(card(2, List.of(vacancy(3, List.of(leaf(4))))), vacancy(5, List.of())))));
        write("multi-root", List.of(
            card(1, List.of(card(3, List.of(leaf(7), leaf(8), leaf(9))), leaf(4), card(5, List.of(leaf(10))))),
            card(2, List.of(card(6, List.of(card(11, List.of(leaf(12))), leaf(13))))), leaf(14)));
        String wide = "W".repeat(34);
        var plain = card(1, wide, null, wide, List.of());
        var contractor = card(2, wide, wide, wide, List.of());
        plain.occupant().synchronizeEmail(EmailAddress.of("m".repeat(34) + "@example.test"));
        contractor.occupant().synchronizeEmail(EmailAddress.of("m".repeat(34) + "@example.test"));
        String unknown = "\u1671".repeat(34);
        write("wide-glyph", List.of(plain, contractor, card(3, unknown, unknown, unknown, List.of()),
            card(4, "É\"\\<>&\r\ni\ni\ri", "Supplier & Co", "Research <Lead>", List.of())));
        var managers = new ArrayList<OrgChartNode>();
        int id = 100;
        for (int m = 10; m < 100; m++) {
            var reports = new ArrayList<OrgChartNode>();
            for (int r = 0; r < 10; r++) reports.add(leaf(id++));
            managers.add(card(m, reports));
        }
        var leaders = new ArrayList<OrgChartNode>();
        for (int leader = 0; leader < 8; leader++) {
            int start = leader * 90 / 8, end = (leader + 1) * 90 / 8;
            leaders.add(card(leader + 2, managers.subList(start, end)));
        }
        write("broad-999", List.of(card(1, leaders)));
        var directReports = new ArrayList<OrgChartNode>();
        for (int report = 2; report <= 999; report++) directReports.add(leaf(report));
        write("star-999", List.of(card(1, directReports)));
        OrgChartNode deep = leaf(10);
        for (int level = 9; level > 0; level--) deep = card(level, List.of(deep));
        write("deep-10", List.of(deep));
    }
}
''')
classpath = str(output / 'application/BOOT-INF/classes') + os.pathsep + str(output / 'application/BOOT-INF/lib/*')
subprocess.run(['javac', '-cp', classpath, '-d', str(output), str(source)], check=True)
java = ['docker', 'run', '--rm', '--network', 'none', '--volume', str(output) + ':/verification',
        '--env', 'BPL_JAVA_NMT_ENABLED=false',
        '--entrypoint', '/cnb/lifecycle/launcher', image, '--', 'java', '-cp',
        '/verification:/workspace/BOOT-INF/classes:/workspace/BOOT-INF/lib/*', 'GraphvizFixtures', '/verification']
subprocess.run(java, check=True)
selected = re.search(r'splines=(\w+)', (output / 'multi-root.dot').read_text()).group(1)
assert selected in ('ortho', 'polyline'), 'Unexpected routing'
for routing in ('ortho', 'polyline'):
    (output / ('multi-root-' + routing + '.dot')).write_text(
        (output / 'multi-root.dot').read_text().replace('splines=' + selected, 'splines=' + routing))

def render(name, format):
    """Container timeout kills dot; host timeout also bounds daemon/launcher problems."""
    container = 'org-chart-verification-' + str(os.getpid()) + '-' + name + '-' + format
    command = ['docker', 'run', '--rm', '--read-only', '-i', '--name', container, '--network', 'none',
               '--volume', str(output) + ':/verification',
               '--entrypoint', '/cnb/lifecycle/launcher', image, '--', 'timeout', '--signal=KILL', '10s',
               'dot', '-T' + format, '-o', '/verification/' + name + '.' + format]
    started = time.monotonic()
    try:
        result = subprocess.run(command, input=(output / (name + '.dot')).read_bytes(),
                                capture_output=True, timeout=10)
    except subprocess.TimeoutExpired:
        subprocess.run(['docker', 'rm', '-f', container], capture_output=True, timeout=10)
        raise AssertionError(name + ': exceeded 10 seconds')
    elapsed = time.monotonic() - started
    (output / (name + '.' + format + '.stderr')).write_bytes(result.stderr)
    (output / (name + '.' + format + '.launcher.log')).write_bytes(result.stdout)
    assert result.returncode == 0, name + ': Graphviz failed; see stderr artifact'
    assert elapsed < 10, name + ': exceeded 10 seconds'
    assert 0 < (output / (name + '.' + format)).stat().st_size <= limit, name + ': empty output or exceeded 16 MiB'
    assert not re.search(rb'(?i)warning:|error:', result.stderr), name + ': Graphviz/fontconfig warning/error'
    return elapsed

def sample_path(points):
    samples = [points[0]]
    for offset in range(1, len(points), 3):
        p0, p1, p2, p3 = points[offset-1:offset+3]
        for step in range(1, 21):
            t = step/20
            samples.append(tuple((1-t)**3*p0[k]+3*(1-t)**2*t*p1[k]+3*(1-t)*t*t*p2[k]+t**3*p3[k] for k in (0,1)))
    return samples

def boundary(point, outline):
    # Compare with the actual rounded card outline, not its rectangular bounds.
    for start, end in zip(outline, outline[1:]):
        dx, dy = end[0]-start[0], end[1]-start[1]
        length_squared = dx*dx+dy*dy
        t = 0 if length_squared == 0 else max(0,min(1,((point[0]-start[0])*dx+(point[1]-start[1])*dy)/length_squared))
        if math.hypot(point[0]-start[0]-t*dx,point[1]-start[1]-t*dy) <= 1:
            return True
    return False

def intersects_interior(start, end, box):
    # Liang–Barsky slab clipping against a slightly inset card; grazing its border is valid.
    low, high = 0.0, 1.0
    for a, b, lower, upper in ((start[0], end[0], box[0]+0.5, box[2]-0.5),
                               (start[1], end[1], box[1]+0.5, box[3]-0.5)):
        delta = b - a
        if abs(delta) < 1e-9:
            if not lower < a < upper: return False
        else:
            t1, t2 = (lower-a)/delta, (upper-a)/delta
            low, high = max(low, min(t1,t2)), min(high, max(t1,t2))
            if low >= high: return False
    return low < high

def validate(name, expected_nodes, expected_edges):
    root = ET.parse(output / (name + '.svg')).getroot()
    ns = {'s': 'http://www.w3.org/2000/svg'}
    nodes = [g for g in root.findall('.//s:g', ns) if 'node' in g.get('class', '').split()]
    edges = [g for g in root.findall('.//s:g', ns) if 'edge' in g.get('class', '').split()]
    assert len(nodes) == expected_nodes and len(edges) == expected_edges, name + ': incorrect visible counts'
    assert len({g.find('s:title', ns).text for g in nodes}) == expected_nodes, name + ': repeated employee'
    assert all('employee-card' in g.get('class', '').split() for g in nodes), name + ': unexpected node'
    if name == 'vacancies':
        vacant = [g for g in nodes if any(t.text == 'Vacant' for t in g.findall('.//s:text', ns))]
        assert len(vacant) == 3, 'Vacant root, manager and leaf must remain visible'
        for card in vacant:
            assert any(p.get('stroke-dasharray') for p in card.findall('.//s:path', ns)), 'Vacancy needs dashed border'
            labels = [t.text for t in card.findall('.//s:text', ns)]
            assert 'Lead <R&D>' in labels and not any('@' in (t or '') for t in labels), 'Vacancy labels leak person data'
    viewbox = [float(x) for x in root.attrib['viewBox'].split()]
    assert len(viewbox) == 4 and all(math.isfinite(x) for x in viewbox) and min(viewbox[2:]) > 0
    assert root.attrib['width'].endswith('pt') and root.attrib['height'].endswith('pt'), 'Must retain natural point dimensions'
    width, height = float(root.attrib['width'][:-2]), float(root.attrib['height'][:-2])
    assert abs(width-viewbox[2]) < 1 and abs(height-viewbox[3]) < 1, 'Unexpected scaling'
    if name == 'broad-999': assert width*4/3 > 1280 and height*4/3 > 720, 'Broad fixture must exceed both viewport axes'
    if name == 'star-999': assert width*4/3 > 1280, 'Star fixture must exceed the viewport width'
    if name == 'deep-10': assert height*4/3 > 720

    geometry = json.loads((output / (name + '.json')).read_text())
    objects = {o['_gvid']: o for o in geometry['objects'] if o['name'].startswith('position_')}
    boxes = {}
    outlines = {}
    transform = root.find('s:g', ns).attrib['transform']
    tx_graph, ty_graph = map(float, re.search(r'translate\(([-\d.]+)[ ,]+([-\d.]+)\)', transform).groups())
    for key, obj in objects.items():
        w, h = float(obj['width'])*72, float(obj['height'])*72
        assert abs(w-195) < 0.1 and abs(h-129) < 0.1, name + ': card size changed'
        # Graphviz rounds the string `pos` to six significant digits, losing points
        # on very wide graphs. Draw coordinates retain the actual SVG precision.
        outline = next(d['points'] for d in obj['_ldraw_'] if d['op'] == 'B')
        outlines[key] = sample_path(outline)
        box = (min(p[0] for p in outline), min(p[1] for p in outline),
               max(p[0] for p in outline), max(p[1] for p in outline))
        assert abs(box[2]-box[0]-195) < 0.1 and abs(box[3]-box[1]-129) < 0.1
        boxes[key] = box
        # Graphviz's natural pad=18 pt leaves room for the 6.75px CSS drop shadow.
        assert box[0]+tx_graph >= 17.5 and ty_graph-box[3] >= 17.5, name + ': clipped shadow padding'
        assert width-(box[2]+tx_graph) >= 17.5 and height-(ty_graph-box[1]) >= 17.5, name + ': clipped shadow padding'
        font_size = 14
        for drawing in obj.get('_ldraw_', []):
            if drawing['op'] == 'F': font_size = drawing['size']
            if drawing['op'] == 'T' and drawing['text'].strip():
                tx, ty = drawing['pt']
                tw = drawing['width']
                left = tx if drawing['align'] == 'l' else tx-tw if drawing['align'] == 'r' else tx-tw/2
                assert left >= box[0]+10 and left+tw <= box[2]-10, name + ': text overflow ' + obj['name']
                assert ty-font_size*0.3 >= box[1] and ty+font_size <= box[3], name + ': vertical text overflow'
    entries = list(boxes.items())
    for index, (_, a) in enumerate(entries):
        for _, b in entries[index+1:]:
            assert a[2] <= b[0] or b[2] <= a[0] or a[3] <= b[1] or b[3] <= a[1], name + ': overlapping cards'
    visible = [e for e in geometry.get('edges', []) if e.get('style') != 'invis']
    assert len(visible) == expected_edges
    svg_titles = {g.find('s:title', ns).text for g in edges}
    routing_issues = []
    for edge in visible:
        tail, head = edge['tail'], edge['head']
        assert tail in boxes and head in boxes, name + ': orphan edge'
        assert objects[tail]['name'] + '->' + objects[head]['name'] in svg_titles, name + ': missing SVG edge'
        assert boxes[tail][1] > boxes[head][3], name + ': rank inversion'
        paths = [d['points'] for d in edge.get('_draw_', []) if d['op'] == 'b']
        assert len(paths) == 1, name + ': disconnected/orphan path segments'
        points = paths[0]
        if not boundary(points[0], outlines[tail]) or not boundary(points[-1], outlines[head]):
            routing_issues.append('unattached edge ' + objects[tail]['name'] + ' -> ' + objects[head]['name'])
        # Graphviz uses cubic paths even for straight/orthogonal lines: sample the curve,
        # then test every segment exactly against card interiors (including endpoint cards).
        samples = sample_path(points)
        for card_id, box in boxes.items():
            if (max(p[0] for p in points) < box[0] or min(p[0] for p in points) > box[2]
                    or max(p[1] for p in points) < box[1] or min(p[1] for p in points) > box[3]):
                continue
            if any(intersects_interior(a,b,box) for a,b in zip(samples,samples[1:])):
                routing_issues.append('edge crosses card ' + objects[card_id]['name'])
    ranks = len({round((box[1]+box[3])/2, 1) for box in boxes.values()})
    if name == 'broad-999': assert ranks == 4
    if name == 'star-999': assert ranks == 2
    if name == 'deep-10': assert ranks == 10
    if name.startswith('multi-root'):
        roots = [key for key in boxes if key not in {e['head'] for e in visible}]
        assert len({round(boxes[key][3],1) for key in roots}) == 1, 'Roots must share rank'
    return {'nodes': len(nodes), 'edges': len(edges), 'ranks': ranks, 'bytes': (output/(name+'.svg')).stat().st_size,
            'widthPt': width, 'heightPt': height, 'routingIssues': sorted(set(routing_issues))}

fixtures = [('vacancies',5,4), ('minimal',1,0), ('multi-root',14,11), ('wide-glyph',4,0),
            ('broad-999',999,998), ('star-999',999,998), ('deep-10',10,9),
            ('multi-root-ortho',14,11), ('multi-root-polyline',14,11)]
results = {}
for name, nodes, edges in fixtures:
    elapsed = render(name, 'svg')
    render(name, 'json')  # Font-shaped widths and exact path coordinates from the same packaged renderer.
    results[name] = validate(name, nodes, edges)
    results[name]['elapsedSeconds'] = round(elapsed, 3)
subprocess.run(java + ['decorate'] + [name for name, _, _ in fixtures], check=True)
for name, _, _ in fixtures:
    size = (output / (name+'.svg')).stat().st_size
    assert size <= limit, name + ': decorated SVG exceeds 16 MiB'
    results[name]['bytes'] = size
    print(name + ': ' + json.dumps(results[name]), flush=True)
(output/'summary.json').write_text(json.dumps({'image': metadata['Id'], 'selectedRouting': selected, 'fixtures': results}, indent=2)+'\n')
# The alternative comparison may fail its routing oracle; the production routing must pass every shape.
for name, _, _ in fixtures:
    if name != 'multi-root-' + ('polyline' if selected == 'ortho' else 'ortho'):
        assert not results[name]['routingIssues'], name + ': ' + '; '.join(results[name]['routingIssues'])
print('PASS: packaged Graphviz/font, bounded rendering, counts, card/text geometry, edges, ranks and natural dimensions.')
print('Artifacts: ' + str(output))
PY

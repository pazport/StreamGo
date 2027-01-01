"""Checks every component name used in XML and code exists (built in, or defined here),
and that every onChange/observeField callback is defined somewhere in that component's scripts."""
import glob, os, re, sys
root = os.path.join(os.path.dirname(__file__), "..")
builtin = {"Group", "Poster", "Label", "Rectangle", "MaskGroup", "RowList", "MarkupGrid", "MarkupList", "LabelList",
           "Video", "Timer", "ScrollableText", "ContentNode", "MiniKeyboard", "Keyboard", "Font", "Task", "Scene", "Node",
           "Animation", "FloatFieldInterpolator", "Vector2DFieldInterpolator", "ColorFieldInterpolator"}
defined, extends, scripts, xmls = {}, {}, {}, {}
for x in glob.glob(os.path.join(root, "components", "**", "*.xml"), recursive=True):
    s = open(x).read()
    m = re.search(r'<component name="(\w+)" extends="(\w+)"', s)
    defined[m[1]] = x; extends[m[1]] = m[2]; xmls[m[1]] = s
    d = os.path.dirname(x)
    paths = []
    for u in re.findall(r'<script [^>]*uri="([^"]+)"', s):
        paths.append(os.path.join(root, u[len("pkg:/"):]) if u.startswith("pkg:/") else os.path.join(d, u))
    scripts[m[1]] = paths
errors = []
known = builtin | set(defined)
for name, s in xmls.items():
    for tag in re.findall(r'<(\w+)[\s/>]', s):
        if tag not in known and tag not in {"component", "interface", "field", "script", "children", "function"} and not tag[0].islower():
            errors.append(f"{name}: unknown child <{tag}>")
    for ic in re.findall(r'itemComponentName="(\w+)"', s):
        if ic not in known: errors.append(f"{name}: unknown itemComponentName {ic}")
    if extends[name] not in known: errors.append(f"{name}: extends unknown {extends[name]}")
def all_scripts(n):
    out = list(scripts.get(n, []))
    if extends.get(n) in defined: out += all_scripts(extends[n])
    return out
for name in defined:
    code = ""
    for p in all_scripts(name):
        if not os.path.exists(p): errors.append(f"{name}: missing script {p}"); continue
        code += open(p).read()
    funcs = set(re.findall(r'(?im)^\s*(?:sub|function)\s+(\w+)', code))
    callbacks = re.findall(r'onChange="(\w+)"', xmls[name]) + re.findall(r'observeField(?:Scoped)?\("\w+",\s*"(\w+)"\)', code)
    callbacks += re.findall(r'startRequest\([^\n]*,\s*"(\w+)"\)', code)
    for cb in callbacks:
        if cb not in funcs: errors.append(f"{name}: callback {cb} not defined")
    for created in re.findall(r'CreateObject\("roSGNode",\s*"(\w+)"\)', code):
        if created not in known: errors.append(f"{name}: creates unknown {created}")
    if extends[name] == "Task":
        fn = re.search(r'functionName = "(\w+)"', code)
        if not fn or fn[1] not in funcs: errors.append(f"{name}: task function missing")
# Screens pushed by MainScene.
for screen in re.findall(r'push\("(\w+)"', open(os.path.join(root, "components", "MainScene.brs")).read()):
    if screen not in defined: errors.append(f"MainScene pushes unknown {screen}")
print("\n".join(errors) or f"ok: {len(defined)} components")
sys.exit(1 if errors else 0)

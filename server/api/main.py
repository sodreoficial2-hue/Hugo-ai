"""HUGO AI — api-gateway do servidor complementar.
FastAPI + WebSocket + SQLite persistente. Custos reais em /custo; sem créditos próprios."""
import asyncio, json, os, sqlite3, threading, time, uuid
from contextlib import asynccontextmanager
from fastapi import FastAPI, HTTPException, Request, WebSocket, WebSocketDisconnect
import uvicorn

TOKEN = os.environ.get("HUGO_TOKEN", "")
DB_PATH = os.environ.get("HUGO_DB", "data/jobs.db")
_lock = threading.Lock()
_subscribers = {}

def db():
    os.makedirs(os.path.dirname(DB_PATH) or ".", exist_ok=True)
    con = sqlite3.connect(DB_PATH)
    con.row_factory = sqlite3.Row
    return con

@asynccontextmanager
async def lifespan(app):
    with db() as con:
        con.execute("CREATE TABLE IF NOT EXISTS jobs(id TEXT PRIMARY KEY, rotulo TEXT, categoria TEXT, ambiente TEXT, estado TEXT, checkpoint TEXT, criado REAL, atualizado REAL)")
        con.execute("CREATE TABLE IF NOT EXISTS custo(chave TEXT PRIMARY KEY, valor REAL, atualizado REAL)")
        con.execute("CREATE TABLE IF NOT EXISTS telemetria(ts REAL, payload TEXT)")
    yield

app = FastAPI(title="hugo-api-gateway", version="0.1.1", lifespan=lifespan)

def exigir_auth(request: Request):
    if TOKEN and request.headers.get("X-HUGO-TOKEN") != TOKEN:
        raise HTTPException(status_code=401, detail="token ausente ou inválido")

def broadcast(job_id, ev):
    for q in _subscribers.get(job_id, []):
        q.put_nowait(ev)

@app.get("/health")
def health():
    return {"ok": True, "servico": "hugo-api-gateway", "ts": round(time.time(), 3)}

@app.post("/telemetry")
async def telemetry(request: Request):
    exigir_auth(request)
    dados = await request.json()
    with _lock, db() as con:
        con.execute("INSERT INTO telemetria VALUES (?, ?)", (time.time(), json.dumps(dados, ensure_ascii=False)))
    return {"recebido": True, "dispositivo": dados.get("modelo")}

@app.post("/jobs")
async def criar_job(request: Request):
    exigir_auth(request)
    d = await request.json()
    jid = str(uuid.uuid4())
    agora = time.time()
    with _lock, db() as con:
        con.execute("INSERT INTO jobs VALUES (?,?,?,?,?,?,?,?)",
                    (jid, d.get("rotulo", ""), d.get("categoria", ""), d.get("ambiente", "servidor"), "planejando", None, agora, agora))
    broadcast(jid, {"tipo": "estado", "estado": "planejando"})
    return {"id": jid, "estado": "planejando"}

@app.get("/jobs")
def listar_jobs():
    with db() as con:
        return [dict(r) for r in con.execute("SELECT * FROM jobs ORDER BY atualizado DESC LIMIT 200")]

@app.get("/jobs/{jid}")
def obter_job(jid: str):
    with db() as con:
        r = con.execute("SELECT * FROM jobs WHERE id=?", (jid,)).fetchone()
    if not r:
        raise HTTPException(status_code=404, detail="job não encontrado")
    return dict(r)

@app.post("/jobs/{jid}/state")
async def estado_job(jid: str, request: Request):
    exigir_auth(request)
    d = await request.json()
    with _lock, db() as con:
        con.execute("UPDATE jobs SET estado=?, checkpoint=?, atualizado=? WHERE id=?",
                    (d.get("estado"), d.get("checkpoint"), time.time(), jid))
    broadcast(jid, {"tipo": "estado", "estado": d.get("estado"), "checkpoint": d.get("checkpoint")})
    return {"ok": True}

@app.post("/tasks")
async def tasks(request: Request):
    exigir_auth(request)
    d = await request.json()
    jid = str(uuid.uuid4())
    agora = time.time()
    with _lock, db() as con:
        con.execute("INSERT INTO jobs VALUES (?,?,?,?,?,?,?,?)",
                    (jid, (d.get("titulo", "") or "")[:120], "programacao", "servidor", "fila_openhands", None, agora, agora))
    broadcast(jid, {"tipo": "info", "msg": "tarefa aceita; o worker do OpenHands será ancorado na etapa 4"})
    return {"aceito": True, "job": jid}

@app.get("/custo")
def custo():
    with db() as con:
        rows = [dict(r) for r in con.execute("SELECT * FROM custo")]
    return {"custos_reais": rows,
            "nota": "custos de infraestrutura apenas; o Hugo AI não cobra créditos próprios"}

@app.websocket("/ws/jobs/{jid}")
async def ws_job(ws: WebSocket, jid: str):
    await ws.accept()
    q = asyncio.Queue()
    _subscribers.setdefault(jid, []).append(q)
    try:
        while True:
            ev = await q.get()
            await ws.send_text(json.dumps(ev, ensure_ascii=False))
    except WebSocketDisconnect:
        pass
    finally:
        lst = _subscribers.get(jid, [])
        if q in lst:
            lst.remove(q)

if __name__ == "__main__":
    uvicorn.run(app, host="0.0.0.0", port=int(os.environ.get("PORT", "8080")))

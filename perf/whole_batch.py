#!/usr/bin/env python3
"""Take the batch of the demo data through both rounds and the allocation over HTTP, while every student loads a page
every 20 seconds. Prints how long the steps of the administrator take and how long the pages take meanwhile.

Usage: whole_batch.py <batch id> [base URL, default: http://localhost:8080]
The administrator is ADMIN_USERNAME with ADMIN_PASSWORD, by default the account of the dev profile. ADMITTED is the
part of the applications that the teachers admit, by default 0.3; with 0 all students are left for the allocation.
"""
import http.cookiejar
import json
import os
import random
import ssl
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor

BATCH = int(sys.argv[1])
BASE = (sys.argv[2] if len(sys.argv) > 2 else "http://localhost:8080") + "/api"
STUDENTS, TEACHERS, POLLING_SECONDS = 1000, 100, 20
ADMITTED = float(os.environ.get("ADMITTED", 0.3))
TLS = ssl.create_default_context()
TLS.check_hostname, TLS.verify_mode = False, ssl.CERT_NONE  # The certificate may be self-signed


class User:
  def __init__(self, username, password="demo-password"):
    self.cookies = http.cookiejar.CookieJar()
    self.opener = urllib.request.build_opener(
        urllib.request.HTTPCookieProcessor(self.cookies), urllib.request.HTTPSHandler(context=TLS))
    self.request("GET", "/auth/me")
    form = urllib.parse.urlencode({"username": username, "password": password}).encode()
    status, _ = self.request("POST", "/auth/login", form, "application/x-www-form-urlencoded")
    if status != 200:
      sys.exit(f"Login of {username} failed with {status}")
    self.request("GET", "/auth/me")

  def request(self, method, path, body=None, content_type="application/json"):
    headers = {"Content-Type": content_type}
    headers.update({"X-XSRF-TOKEN": c.value for c in self.cookies if c.name == "XSRF-TOKEN"})
    data = body if isinstance(body, bytes) else json.dumps(body).encode() if body is not None else None
    try:
      with self.opener.open(urllib.request.Request(BASE + path, data, headers, method=method)) as response:
        status, content = response.status, response.read()
    except urllib.error.HTTPError as error:
      status, content = error.code, error.read()
    if status >= 500:
      print(f"{method} {path}: {status} {content.decode()}")
    return status, json.loads(content) if content else None

  def get(self, path):
    return self.request("GET", f"{path}{'&' if '?' in path else '?'}batchId={BATCH}")[1]


def keep_loading(student, times, stop):
  stop.wait(random.random() * POLLING_SECONDS)
  while not stop.is_set():
    begin = time.monotonic()
    student.get(random.choice(["/student/topics", "/student/applications"]))
    times.append((begin, time.monotonic() - begin))
    stop.wait(POLLING_SECONDS)


def submit(student):
  page = student.get(f"/student/topics?availableOnly=true&size=100&page={random.randint(1, 2)}")
  topics = page["topics"]["items"] if page["round"] else []
  for topic in random.sample(topics, min(3, len(topics))):
    student.request("POST", "/student/applications", {"roundId": page["round"]["id"], "topicId": topic["id"]})


def decide(teacher):
  for application in teacher.get("/teacher/applications?decidableOnly=true&size=100")["applications"]["items"]:
    if random.random() < ADMITTED:
      teacher.request("POST", f"/teacher/applications/{application['id']}/admit")


def confirm(student):
  for admission in student.get("/student/admissions"):
    if admission["status"] == "PENDING" and random.random() < 0.9:
      student.request("POST", f"/student/admissions/{admission['id']}/confirm")


def main():
  random.seed(1)
  threads = ThreadPoolExecutor(50)
  admin = User(os.environ.get("ADMIN_USERNAME", "admin"), os.environ.get("ADMIN_PASSWORD", "dev-password"))
  students = list(threads.map(User, [str(20230000 + n) for n in range(1, STUDENTS + 1)]))
  teachers = list(threads.map(User, [f"T{n:03}" for n in range(1, TEACHERS + 1)]))
  times, stop = [], threading.Event()
  for student in students:
    threading.Thread(target=keep_loading, args=(student, times, stop), daemon=True).start()
  time.sleep(POLLING_SECONDS)

  def measure(name, path, body):
    begin = time.monotonic()
    status, answer = admin.request("POST", path, body)
    seconds = time.monotonic() - begin
    time.sleep(1)
    pages = sorted(t for start, t in times if begin - 1 < start < begin + seconds + 1)
    print(f"{name:32} {seconds:6.2f} s   {len(pages):4} pages, slowest {pages[-1]:.2f} s", flush=True)
    if status != 200:
      sys.exit(f"{status} {answer}")
    return answer

  while True:
    batch = admin.request("GET", f"/admin/batches/{BATCH}")[1]
    current = batch["currentStage"]
    round_id = next(r["id"] for r in batch["rounds"] if r["status"] != "CLOSED")
    if current["stage"] in ("FILLING", "PREF_FILLING"):
      list(threads.map(submit, students))
    elif current["stage"].startswith("PROCESSING"):
      list(threads.map(decide, teachers))
    elif current["stage"] == "CONFIRMING":
      list(threads.map(confirm, students))
    elif current["stage"] == "PREF_CLOSED":
      break
    measure(f"advance from {current['roundNo']} {current['stage']}", f"/admin/rounds/{round_id}/advance",
            {"currentStage": current, "confirmationReason": "压测"})
  run = measure("freeze", f"/admin/rounds/{round_id}/allocation/freeze", {"confirmationReason": "压测"})
  measure("commit", f"/admin/rounds/{round_id}/allocation/commit", {"runId": run["id"]})
  stop.set()
  print({key: run[key] for key in ("poolSize", "preferenceCount", "randomCount", "unassignedCount")})
  seconds = sorted(t for _, t in times)
  print(f"{len(seconds)} pages in all, P95 {seconds[len(seconds) * 95 // 100]:.2f} s, slowest {seconds[-1]:.2f} s")


if __name__ == "__main__":
  main()

"""Restart a disposable Compose store and compare its persisted business records."""
import os
import subprocess
import sys

if os.environ.get("GLOW_DISPOSABLE_TEST_STORE") != "true":
    raise SystemExit("Set GLOW_DISPOSABLE_TEST_STORE=true for the disposable store.")

compose = ["docker", "compose", *sys.argv[1:]]
snapshot = """
select (select count(*) from products),
       (select count(*) from users),
       count(*), sum(total), md5(string_agg(id::text,',' order by id)),
       (select sum(stock) from inventory), (select sum(reserved) from inventory),
       (select count(*) from flyway_schema_history where success)
from orders;
"""


def read_snapshot():
    args = ["exec", "-T", "postgres", "sh", "-ec",
            'exec psql -XAt -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"']
    return subprocess.check_output(compose + args, input=snapshot, text=True).strip()


before = read_snapshot()
if int(before.split("|")[2]) == 0:
    raise SystemExit("Checkout acceptance must create orders before the persistence check.")
subprocess.run(compose + ["restart", "postgres", "redis", "mail", "object-storage", "backend", "frontend"], check=True)
subprocess.run(compose + ["up", "-d", "--no-build", "--wait"], check=True)
if before != read_snapshot():
    raise SystemExit("Store snapshot changed across restart.")
print("Persistence passed. Product, user and order counts, total, order checksum, stock, reservations and migrations:", before)

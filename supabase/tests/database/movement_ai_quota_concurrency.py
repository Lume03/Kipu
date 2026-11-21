"""Race independent connections against the monthly and shared daily caps in local Kipu."""

import concurrent.futures
import json
import subprocess
import uuid


def psql(sql):
    return subprocess.run(
        ["docker", "exec", "-i", "supabase_db_kipu", "psql", "-XAt",
         "-v", "ON_ERROR_STOP=1", "-U", "postgres", "-d", "postgres"],
        input=sql, text=True, capture_output=True, check=True, timeout=30,
    ).stdout.strip()


def race(owners):
    with concurrent.futures.ThreadPoolExecutor(max_workers=len(owners)) as pool:
        return list(pool.map(
            lambda owner: json.loads(psql(f"SELECT public.movement_ai_quota('{owner}', 'consume');")),
            owners,
        ))


def main():
    owners = [str(uuid.uuid4()) for _ in range(6)]
    owner_rows = ", ".join(f"('{owner}', '{owner}@example.test')" for owner in owners)
    owner_list = ", ".join(f"'{owner}'" for owner in owners)
    day = "(now() AT TIME ZONE 'America/Lima')::date"
    free, daily, used = psql(
        f"SELECT free_monthly, global_daily,"
        f" (SELECT used FROM internal.movement_ai_daily_usage WHERE day = {day})"
        " FROM internal.movement_ai_limits WHERE singleton;"
    ).split("|")
    try:
        psql(f"""
            INSERT INTO auth.users(id,email) VALUES {owner_rows};
            DELETE FROM internal.movement_ai_daily_usage WHERE day = {day};
            UPDATE internal.movement_ai_limits SET free_monthly=2, global_daily=100;
        """)
        outcomes = race([owners[0]] * 6)
        assert sum(row["code"] is None for row in outcomes) == 2, outcomes
        assert sum(row["code"] == "QUOTA_EXHAUSTED" for row in outcomes) == 4, outcomes
        assert psql(f"SELECT used FROM internal.movement_ai_daily_usage WHERE day = {day};") == "2"

        psql("UPDATE internal.movement_ai_limits SET global_daily=4;")
        outcomes = race(owners[1:])
        assert sum(row["code"] is None for row in outcomes) == 2, outcomes
        assert sum(row["code"] == "DAILY_LIMIT" for row in outcomes) == 3, outcomes
        assert psql(f"SELECT sum(used) FROM internal.movement_ai_monthly_usage WHERE user_id IN ({owner_list});") == "4"
        print("Passed: six concurrent calls share two monthly slots; five users share two daily slots.")
    finally:
        restore_usage = f"INSERT INTO internal.movement_ai_daily_usage VALUES ({day}, {int(used)});" if used else ""
        psql(f"""
            BEGIN;
            DELETE FROM auth.users WHERE id IN ({owner_list});
            UPDATE internal.movement_ai_limits SET free_monthly={int(free)}, global_daily={int(daily)};
            DELETE FROM internal.movement_ai_daily_usage WHERE day = {day};
            {restore_usage}
            COMMIT;
        """)


if __name__ == "__main__":
    main()

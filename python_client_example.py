#!/usr/bin/env python3
"""
Simple Python client to interact with GDC Coordinator via HTTP API.

This allows you to programmatically execute SQL commands without using the terminal.
Perfect for bulk operations like inserting thousands of rows using AI-generated data.

Usage:
    python python_client_example.py
"""

import requests
import json
import time
import random
import re

# GDC API endpoint
GDC_API_URL = "http://localhost:9000/execute"
#GDC_API_URL = "http://192.168.1.101:9000/execute"


def execute_sql(sql_command, username="api_user"):
    """
    Execute a SQL command via GDC HTTP API.
    
    Args:
        sql_command: SQL command to execute (e.g., "INSERT INTO table VALUES (...)")
        username: Optional username for the operation (default: "api_user")
    
    Returns:
        Response text from GDC
    """
    payload = {
        "sql": sql_command,
        "username": username
    }
    
    try:
        response = requests.post(GDC_API_URL, json=payload, timeout=30)
        response.raise_for_status()
        
        # Parse JSON response
        result = response.json()
        if "error" in result:
            return f"ERROR: {result['error']}"
        return result.get("result", "Success")
        
    except requests.exceptions.ConnectionError:
        return "ERROR: Cannot connect to GDC. Make sure GDC is running on port 9000."
    except requests.exceptions.Timeout:
        return "ERROR: Request timed out."
    except Exception as e:
        return f"ERROR: {str(e)}"


def bulk_insert_example():
    """
    Example: Insert multiple rows programmatically.
    You can use this with AI APIs (like Gemini) to generate data.
    """
    print("=== Bulk Insert Example ===\n")
    
    # Example: Insert 10 rows
    table_name = "icecreams"  # Change to your table name
    columns = ["flavor", "price", "stock"]  # Change to your columns
    
    # Example data (in real use, generate this with AI)
    data_rows = [
        ("Vanilla", "3.50", "100"),
        ("Chocolate", "3.75", "150"),
        ("Strawberry", "4.00", "80"),
        ("Mint Chip", "4.25", "120"),
        ("Rocky Road", "4.50", "90"),
        ("Cookie Dough", "4.75", "110"),
        ("Pistachio", "5.00", "70"),
        ("Butter Pecan", "4.50", "95"),
        ("Neapolitan", "3.95", "85"),
        ("Coffee", "4.25", "100")
    ]
    
    print(f"Inserting {len(data_rows)} rows into {table_name}...")
    
    success_count = 0
    error_count = 0
    
    for i, row in enumerate(data_rows, 1):
        # Build INSERT statement
        values_str = ", ".join([f"'{val}'" if isinstance(val, str) else str(val) for val in row])
        sql = f"INSERT INTO {table_name} VALUES ({values_str})"
        
        print(f"[{i}/{len(data_rows)}] Executing: {sql}")
        result = execute_sql(sql)
        
        if result.startswith("ERROR"):
            print(f"  ❌ Failed: {result}")
            error_count += 1
        else:
            print(f"  ✅ Success: {result}")
            success_count += 1
        
        # Small delay to avoid overwhelming the server
        time.sleep(0.1)
    
    print(f"\n=== Summary ===")
    print(f"Success: {success_count}")
    print(f"Errors: {error_count}")


def simple_queries_example():
    """
    Example: Basic SQL operations.
    """
    print("\n=== Simple Queries Example ===\n")
    
    # Example queries
    queries = [
        "SHOW DATABASES",
        "USE DATABASE db1",
        "SHOW TABLES",
        "SELECT * FROM icecreams"
    ]
    
    for query in queries:
        print(f"Executing: {query}")
        result = execute_sql(query)
        print(f"Result: {result}\n")


def generate_dummy_user(index=None):
    """
    Generate dummy user data (name and email).
    
    Args:
        index: Optional index to make names unique
    
    Returns:
        Tuple of (name, email)
    """
    first_names = ["Alice", "Bob", "Charlie", "Diana", "Eve", "Frank", "Grace", "Henry", 
                   "Ivy", "Jack", "Kate", "Liam", "Mia", "Noah", "Olivia", "Paul", 
                   "Quinn", "Rachel", "Sam", "Tina", "Uma", "Victor", "Wendy", "Xavier",
                   "Yara", "Zoe", "Alex", "Blake", "Casey", "Drew", "Ellis", "Finley"]
    
    last_names = ["Smith", "Johnson", "Williams", "Brown", "Jones", "Garcia", "Miller",
                  "Davis", "Rodriguez", "Martinez", "Hernandez", "Lopez", "Wilson",
                  "Anderson", "Thomas", "Taylor", "Moore", "Jackson", "Martin", "Lee"]
    
    domains = ["gmail.com", "yahoo.com", "hotmail.com", "outlook.com", "example.com",
               "company.com", "test.com", "mail.com"]
    
    first = random.choice(first_names)
    last = random.choice(last_names)
    
    if index is not None:
        name = f"{first}{index}"
    else:
        name = f"{first} {last}"
    
    email = f"{first.lower()}.{last.lower()}{index if index else random.randint(1, 999)}@{random.choice(domains)}"
    
    return (name, email)


def insert_n_rows(table_name, num_rows, username="api_user"):
    """
    Insert N rows into a table with dummy data.
    
    Args:
        table_name: Name of the table to insert into
        num_rows: Number of rows to insert
        username: Username for GDC operations
    
    Returns:
        Tuple of (success_count, error_count, results)
    """
    print(f"\n🔄 Inserting {num_rows} rows into '{table_name}' table...")
    print("=" * 60)
    
    success_count = 0
    error_count = 0
    results = []
    
    # Determine table structure and generate appropriate data
    for i in range(1, num_rows + 1):
        if table_name.lower() == "users":
            # For users table: (name, email)
            name, email = generate_dummy_user(i)
            sql = f"INSERT INTO {table_name} VALUES ('{name}', '{email}')"
        else:
            # Generic fallback - you can extend this for other tables
            sql = f"INSERT INTO {table_name} VALUES ('value{i}', 'data{i}')"
        
        # Show progress every 10 rows or on last row
        if i % 10 == 0 or i == num_rows:
            print(f"Progress: [{i}/{num_rows}] rows processed...", end="\r")
        
        result = execute_sql(sql, username)
        
        if result.startswith("ERROR"):
            error_count += 1
            results.append(f"Row {i}: {result}")
        else:
            success_count += 1
        
        # Small delay to avoid overwhelming the server
        if i % 50 == 0:  # Slight pause every 50 rows
            time.sleep(0.05)
    
    print("\n" + "=" * 60)
    print(f"✅ Successfully inserted: {success_count} rows")
    if error_count > 0:
        print(f"❌ Failed: {error_count} rows")
    
    return success_count, error_count, results


def parse_insert_command(command):
    """
    Parse commands like "insert 100 into users" or "insert 50 into table_name"
    
    Args:
        command: Command string to parse
    
    Returns:
        Tuple of (num_rows, table_name) or None if invalid
    """
    # Pattern: "insert <number> into <table_name>"
    pattern = r'insert\s+(\d+)\s+into\s+(\w+)'
    match = re.search(pattern, command.lower())
    
    if match:
        num_rows = int(match.group(1))
        table_name = match.group(2)
        return num_rows, table_name
    
    return None


def ai_generated_insert_example():
    """
    Example: How to use with AI APIs (like Google Gemini).
    This is a template - you'll need to add your AI API integration.
    """
    print("\n=== AI-Generated Insert Example (Template) ===\n")
    
    # Template for using with Gemini or other AI APIs
    prompt = """
    Generate 100 ice cream flavors with:
    - Flavor name (creative names)
    - Price (between $3.00 and $5.50)
    - Stock quantity (between 50 and 200)
    
    Return as JSON array of objects with keys: flavor, price, stock
    """
    
    print("Template prompt for AI:")
    print(prompt)
    print("\nTo use with Gemini API:")
    print("1. Install: pip install google-generativeai")
    print("2. Get API key from Google AI Studio")
    print("3. Generate data using Gemini")
    print("4. Parse JSON response")
    print("5. Build INSERT statements and execute using execute_sql()")
    
    # Example structure:
    """
    import google.generativeai as genai
    
    genai.configure(api_key="YOUR_API_KEY")
    model = genai.GenerativeModel('gemini-pro')
    
    response = model.generate_content(prompt)
    # Parse response and extract data
    # Then use execute_sql() to insert
    """


if __name__ == "__main__":
    print("=" * 50)
    print("GDC Python Client Example")
    print("=" * 50)
    print("\nMake sure GDC Coordinator is running!")
    print("Start it with: java -cp target/dbms-test.jar main.GDCCoordinator")
    print("\n" + "=" * 50 + "\n")
    
    # Test connection
    print("Testing connection to GDC...")
    result = execute_sql("SHOW DATABASES")
    if result.startswith("ERROR"):
        print(f"⚠️  {result}")
        print("\nPlease start GDC Coordinator first!")
        exit(1)
    else:
        print("✅ Connected to GDC!\n")
    
    # Run examples
    try:
        # Uncomment the examples you want to run:
        
        # simple_queries_example()
        # bulk_insert_example()
        # ai_generated_insert_example()
        
        # Or use interactively:
        print("Enter SQL commands (or 'quit' to exit):")
        print("Special command: 'insert N into <table>' - inserts N rows with dummy data")
        print("Example: insert 100 into users\n")
        while True:
            sql = input("\nSQL> ").strip()
            if sql.lower() in ['quit', 'exit', 'q']:
                break
            if not sql:
                continue
            
            # Check if it's a bulk insert command
            parsed = parse_insert_command(sql)
            if parsed:
                num_rows, table_name = parsed
                insert_n_rows(table_name, num_rows)
            else:
                # Regular SQL command
                result = execute_sql(sql)
                print(f"Result: {result}")
                
    except KeyboardInterrupt:
        print("\n\nExiting...")


# Python Client Setup Guide

## Quick Setup

### 1. Create Virtual Environment

**On macOS/Linux:**
```bash
python3 -m venv venv
```

**On Windows:**
```bash
python -m venv venv
```

### 2. Activate Virtual Environment

**On macOS/Linux:**
```bash
source venv/bin/activate
```

**On Windows:**
```bash
venv\Scripts\activate
```

### 3. Install Dependencies

```bash
pip install -r requirements.txt
```

## Complete Setup Commands (Copy-Paste)

### macOS/Linux:
```bash
# Create venv
python3 -m venv venv

# Activate venv
source venv/bin/activate

# Install dependencies
pip install -r requirements.txt

# Verify installation
python python_client_example.py
```

### Windows:
```bash
# Create venv
python -m venv venv

# Activate venv
venv\Scripts\activate

# Install dependencies
pip install -r requirements.txt

# Verify installation
python python_client_example.py
```

## Deactivate Virtual Environment

When you're done, deactivate the virtual environment:
```bash
deactivate
```

## Troubleshooting

- **Python not found**: Make sure Python 3.7+ is installed (`python3 --version`)
- **pip not found**: Try `python3 -m pip` instead of `pip`
- **Permission errors**: Don't use `sudo` with venv


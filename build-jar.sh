#!/bin/bash

# Build script for creating JAR file for VM deployment
# Usage: ./build-jar.sh
# Uses Maven to handle dependencies and create a fat JAR with all dependencies included

echo "Building DBMS Test JAR file..."

# Check if Maven is installed
if ! command -v mvn &> /dev/null; then
    echo "✗ Maven is not installed!"
    echo "Please install Maven: https://maven.apache.org/install.html"
    exit 1
fi

echo "Using Maven version:"
mvn -version

# Use Java 21+ for compilation
export JAVA_HOME=$(/usr/libexec/java_home -v 21 2>/dev/null || /usr/libexec/java_home -v 25 2>/dev/null)
export PATH="$JAVA_HOME/bin:$PATH"

echo ""
echo "Using Java version:"
java -version

# Clean previous build
echo ""
echo "Cleaning previous build..."
mvn clean

# Compile and package with Maven
# This will download dependencies (Gson) and create a fat JAR
echo ""
echo "Compiling and packaging with Maven (this may download dependencies)..."
mvn package -DskipTests

if [ $? -ne 0 ]; then
    echo "✗ Maven build failed!"
    exit 1
fi

# Copy the generated JAR to the root directory for convenience
if [ -f target/dbms-test.jar ]; then
    cp target/dbms-test.jar dbms-test.jar
    echo ""
    echo "✓ JAR file created successfully: dbms-test.jar"
    echo "File size: $(ls -lh dbms-test.jar | awk '{print $5}')"
    echo ""
    echo "This JAR includes all dependencies (Gson, etc.) and can be run standalone."
    echo ""
    echo "To transfer to VM:"
    echo "  scp dbms-test.jar ubuntu@<VM_IP>:/home/ubuntu/"
    echo ""
    echo "To run on VM:"
    echo "  Server: java -jar dbms-test.jar [port]"
    echo "  Or:     java -cp dbms-test.jar main.StorageNodeServer [port]"
    echo "  Client: java -cp dbms-test.jar main.StorageNodeClient <SERVER_IP> [port]"
else
    echo "✗ Failed to create JAR file"
    echo "Check Maven output above for errors"
    exit 1
fi

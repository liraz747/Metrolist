#!/bin/bash

# Weblate Submission Script for Metrolist Hebrew Translation

PROJECT="metrolist"
COMPONENT="metrolist-strings"
LANGUAGE="he"
FILE="hebrew_translations.xml"
API_URL="https://hosted.weblate.org/api/translations/$PROJECT/$COMPONENT/$LANGUAGE/file/"

echo "--------------------------------------------------"
echo "Metrolist Weblate Submission Tool"
echo "--------------------------------------------------"

if [ ! -f "$FILE" ]; then
    echo "Error: $FILE not found!"
    exit 1
fi

echo "To submit translations, you need a Weblate API Key."
echo "You can find it here: https://hosted.weblate.org/accounts/profile/#api"
echo ""
read -sp "Enter your Weblate API Key: " API_KEY
echo ""

if [ -z "$API_KEY" ]; then
    echo "Error: API Key cannot be empty."
    exit 1
fi

echo "Uploading $FILE to Weblate..."

# Using curl to upload the file
# method=add means it adds new strings as translations. 
# method=replace would replace the whole file.
response=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$API_URL" \
    -H "Authorization: Token $API_KEY" \
    -F "file=@$FILE" \
    -F "method=add")

if [ "$response" == "201" ] || [ "$response" == "200" ]; then
    echo "Success! Translations uploaded successfully (HTTP $response)."
    echo "View your changes here: https://hosted.weblate.org/translate/$PROJECT/$COMPONENT/$LANGUAGE/"
else
    echo "Failed to upload. HTTP Response Code: $response"
    echo "Possible reasons: Invalid API Key, incorrect component slug, or network issues."
fi

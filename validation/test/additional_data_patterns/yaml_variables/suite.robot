*** Settings ***
Variables    vars.yaml
*** Test Cases ***
YAML Merge String Key Control
    Run Keyword    ${TARGETS}[command]
YAML Integer Key
    Run Keyword    ${INTEGER_KEYS}[${1}]
YAML Boolean Key
    Run Keyword    ${BOOLEAN_KEYS}[${True}]
YAML Float Key
    Run Keyword    ${FLOAT_KEYS}[${1.5}]
YAML Null Key
    Run Keyword    ${NULL_KEYS}[${None}]
*** Keywords ***
Actual Keyword
    No Operation

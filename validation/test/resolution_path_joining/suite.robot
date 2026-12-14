*** Settings ***
Library          OperatingSystem

*** Variables ***
${DIR}     tools
${LEAF}    start

*** Test Cases ***
P1 Slash Name From Suite Variables
    Run Keyword    ${DIR}/${LEAF}

P2 Slash Name From Local Values
    ${d}    Set Variable    tools
    ${l}    Set Variable    start
    Run Keyword    ${d}/${l}

P3 Slash Name With Environment Leaf Control
    ${l}    Get Environment Variable    LEAF
    Run Keyword    ${DIR}/${l}

*** Keywords ***
tools/start
    No Operation

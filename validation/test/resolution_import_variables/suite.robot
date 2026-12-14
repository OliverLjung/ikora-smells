*** Settings ***
Resource         ${DATA_DIR}/helpers.resource
Variables        ${DATA_DIR}/names.yaml

*** Test Cases ***
V01 Name From A Variable File Imported In The Suite Through An Import Variable
    Run Keyword    ${NAME_A}

V01a Name From A Variable File Imported In A Resource Through An Import Variable
    Run Named

V01b Path Shaped Target From Two Values Of A Variable File Imported Through An Import Variable
    Run Path Named

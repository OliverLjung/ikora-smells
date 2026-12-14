*** Settings ***
Resource     targets.resource
Variables    ${CURDIR}/../data/names.yaml

*** Keywords ***
Run Named Clean
    Run Keyword    ${NAME_A}

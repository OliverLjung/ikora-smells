*** Settings ***
Resource     ok_b.resource
Variables    ${CURDIR}/../data/names.yaml

*** Keywords ***
Run Plain
    Run Keyword    ${NAME_C}

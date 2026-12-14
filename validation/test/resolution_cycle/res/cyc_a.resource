*** Settings ***
Resource     cyc_b.resource
Variables    ${CURDIR}/../data/names.yaml

*** Keywords ***
Run Cycle
    Run Keyword    ${NAME_A}

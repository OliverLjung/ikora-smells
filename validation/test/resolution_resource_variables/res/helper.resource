*** Settings ***
Resource     targets.resource
Variables    ${CURDIR}/../data/names.yaml
Variables    missing_one.yaml
Variables    missing_two.yaml

*** Keywords ***
Run Named
    Run Keyword    ${NAME_A}

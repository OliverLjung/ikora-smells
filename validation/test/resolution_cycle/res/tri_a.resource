*** Settings ***
Resource     tri_b.resource
Variables    ${CURDIR}/../data/names.yaml

*** Keywords ***
Run Ring
    Run Keyword    ${NAME_B}

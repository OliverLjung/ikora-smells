*** Settings ***
Variables    ${DATA_DIR}/names.yaml

*** Keywords ***
Run Named
    Run Keyword    ${NAME_A}

Run Path Named
    Run Keyword    ${DIR}/${SCRIPT}

Probe Red
    No Operation

Probe Blue
    No Operation

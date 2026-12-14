*** Settings ***

*** Test Cases ***
08_runtime_computed
    ${path}    Evaluate    '../../resources/deep/LEAF.resource'.replace('LEAF', 'leaf')
    Import Resource    ${path}
    Path Target

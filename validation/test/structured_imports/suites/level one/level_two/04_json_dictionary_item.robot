*** Settings ***
Variables    ../../../data files/nested.json
Resource    ../${PATHS}[resource]
*** Test Cases ***
04_json_dictionary_item
    Shared Action
